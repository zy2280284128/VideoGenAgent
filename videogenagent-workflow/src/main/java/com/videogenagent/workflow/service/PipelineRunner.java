package com.videogenagent.workflow.service;

import com.videogenagent.common.api.R;
import com.videogenagent.workflow.client.AssetClient;
import com.videogenagent.workflow.client.ContentClient;
import com.videogenagent.workflow.client.LlmClient;
import com.videogenagent.workflow.client.RagClient;
import com.videogenagent.workflow.task.TaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 异步流程执行器（固定流水线路径，与 Agent 编排对照）。
 * 独立 Bean 承载 @Async 方法，避免编排服务自注入循环引用。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PipelineRunner {

    private final ContentClient contentClient;
    private final LlmClient llmClient;
    private final AssetClient assetClient;
    private final RagClient ragClient;
    private final TaskService taskService;

    @Async("workflowExecutor")
    public void pipeline(String taskId, String synopsis, Integer episodeCount, Integer episodeDuration) {
        try {
            // 1. 创建项目
            taskService.update(taskId, "DECOMPOSING", "创建项目并解构剧集", null);
            Map<String, Object> projectBody = new java.util.HashMap<>();
            projectBody.put("title", truncate(synopsis, 20));
            projectBody.put("synopsis", synopsis);
            projectBody.put("episodeCount", episodeCount);
            projectBody.put("episodeDuration", episodeDuration);
            R<Map> projectResp = contentClient.createProject(projectBody);
            Map<String, Object> projectData = projectResp.getData();
            Object projectIdObj = projectData == null ? null : projectData.get("id");
            if (!projectResp.isSuccess() || projectIdObj == null) {
                throw new IllegalStateException("创建项目失败: " + projectResp.getMessage());
            }
            Long projectId = Long.valueOf(projectIdObj.toString());
            taskService.bindProject(taskId, projectId);

            // 2. 剧集解构 → 落库（先召回剧本相关 grounding 片段）
            String scriptCtx = retrieveContext("script", synopsis);
            Map<String, Object> decomposeBody = new java.util.HashMap<>();
            decomposeBody.put("synopsis", synopsis);
            decomposeBody.put("context", scriptCtx);
            decomposeBody.put("episodeCount", episodeCount);
            R<Map> decomposeResp = llmClient.decompose(decomposeBody);
            Map<String, Object> decompose = unwrap(decomposeResp.getData());
            contentClient.saveScript(projectId, decompose);

            // 3. 角色设计 → 落库 + 入库 RAG
            taskService.update(taskId, "DESIGNING", "设计角色三视图", null);
            String charCtx = retrieveContext("script", synopsis);
            R<Map> charResp = llmClient.characters(Map.of("synopsis", synopsis, "context", charCtx));
            List<Map<String, Object>> characters = asList(unwrap(charResp.getData()));
            contentClient.saveCharacters(projectId, characters);
            for (Map<String, Object> c : characters) {
                ragClient.upsert(Map.of(
                        "bizType", "character",
                        "refId", String.valueOf(c.get("name")),
                        "title", String.valueOf(c.get("name")),
                        "content", String.valueOf(c.get("profile"))));
            }

            // 4. 分镜规划 → 落库（角色已入库，召回角色人设资料作为 grounding）
            taskService.update(taskId, "STORYBOARDING", "规划分镜", null);
            String sbCtx = retrieveContext("character", synopsis);
            Map<String, Object> sbReq = new java.util.HashMap<>();
            sbReq.put("decompose", decompose);
            sbReq.put("characters", characters);
            sbReq.put("context", sbCtx);
            sbReq.put("episodeCount", episodeCount);
            sbReq.put("episodeDuration", episodeDuration);
            R<Map> sbResp = llmClient.storyboard(sbReq);
            List<Map<String, Object>> boards = asList(unwrap(sbResp.getData()));
            contentClient.saveStoryboards(projectId, boards);

            // 5. 逐分镜出关键帧
            taskService.update(taskId, "IMAGING", "生成关键帧", null);
            List<Map<String, Object>> savedBoards = loadBoards(projectId);
            String refName = characters.isEmpty() ? "Scene" : String.valueOf(characters.get(0).get("name"));
            for (Map<String, Object> b : savedBoards) {
                Long bid = boardId(b);
                if (bid == null) {
                    continue;
                }
                R<Map<String, String>> imgResp = assetClient.image(
                        Map.of("prompt", String.valueOf(b.get("prompt")), "refName", refName));
                String imageUrl = imgResp.getData() == null ? null : imgResp.getData().get("imageUrl");
                contentClient.updateAsset(bid,
                        Map.of("imageUrl", imageUrl, "status", "IMAGED"));
            }

            // 6. 逐分镜生成视频片段
            taskService.update(taskId, "VIDEOING", "生成视频片段", null);
            savedBoards = loadBoards(projectId);
            for (Map<String, Object> b : savedBoards) {
                Long bid = boardId(b);
                if (bid == null) {
                    continue;
                }
                R<Map<String, Object>> vResp = assetClient.video(Map.of(
                        "imageUrl", String.valueOf(b.get("imageUrl")),
                        "prompt", String.valueOf(b.get("prompt")),
                        "duration", 3));
                String videoUrl = vResp.getData() == null ? null : String.valueOf(vResp.getData().get("videoUrl"));
                contentClient.updateAsset(bid,
                        Map.of("videoUrl", videoUrl, "status", "VIDEOD"));
            }

            // 7. 完成，回写聚合结果
            Map<String, Object> result = contentClient.aggregate(projectId).getData();
            taskService.update(taskId, "DONE", "全部完成", result);
        } catch (Exception e) {
            log.error("流程执行失败 taskId={}", taskId, e);
            taskService.update(taskId, "FAILED", e.getMessage(), null);
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asList(Object o) {
        return o == null ? new ArrayList<>() : (List<Map<String, Object>>) o;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> loadBoards(Long projectId) {
        Map<String, Object> agg = contentClient.aggregate(projectId).getData();
        return asList(agg == null ? null : agg.get("storyboards"));
    }

    /** 从 llm 响应内层 Map {data, usage} 中取出产物 data */
    @SuppressWarnings("unchecked")
    private Map<String, Object> unwrap(Map body) {
        return body == null ? Map.of() : (Map<String, Object>) body.get("data");
    }

    private String truncate(String s, int width) {
        if (s == null) return "";
        return s.length() <= width ? s : s.substring(0, width);
    }

    /** 安全取分镜主键，缺失或非数字返回 null（跳过该条，避免 NPE） */
    private Long boardId(Map<String, Object> b) {
        Object id = b == null ? null : b.get("id");
        if (id == null) {
            return null;
        }
        try {
            return Long.valueOf(id.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** RAG 召回 grounding 上下文；检索异常或无召回时降级为空串，不阻断流水线 */
    private String retrieveContext(String bizType, String query) {
        try {
            R<String> resp = ragClient.context(Map.of("bizType", bizType, "query", query, "topK", 5));
            if (resp != null && resp.isSuccess() && resp.getData() != null) {
                return resp.getData();
            }
        } catch (Exception ex) {
            log.warn("RAG 召回失败，降级为空上下文: {}", ex.getMessage());
        }
        return "";
    }
}
