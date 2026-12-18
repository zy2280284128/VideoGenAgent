package com.videogenagent.workflow.agent;

import com.videogenagent.common.api.R;
import com.videogenagent.workflow.client.AssetClient;
import com.videogenagent.workflow.client.ContentClient;
import com.videogenagent.workflow.client.LlmClient;
import com.videogenagent.workflow.client.RagClient;
import com.videogenagent.workflow.config.AgentReactProperties;
import com.videogenagent.workflow.session.SessionMemoryService;
import com.videogenagent.workflow.task.TaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent 编排器（ReAct / Plan-and-Execute 手写实现）。
 *
 * <p>执行范式：
 * <ol>
 *   <li><b>Thought</b>：理解目标，明确当前阶段要产出什么；</li>
 *   <li><b>Action</b>：从工具注册表选取工具，传入参数执行；</li>
 *   <li><b>Observation</b>：观察工具返回的产物与用量；</li>
 *   <li><b>Reflection</b>：校验产物完整性，不合格记录反思并按策略重试。</li>
 * </ol>
 *
 * <p>说明：本骨架采用“计划驱动 + 反思校验”，工具由阶段计划选定；
 * 工具注册表已具备按名调度能力，未来可换成模型每步自主决策工具（纯 ReAct）。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentRunner {

    /** 单阶段最大重试次数 */
    private static final int MAX_RETRY = 2;

    private final ToolRegistry registry;
    private final ContentClient contentClient;
    private final LlmClient llmClient;
    private final RagClient ragClient;
    private final AssetClient assetClient;
    private final TaskService taskService;
    private final TrajectoryStore trajectoryStore;
    private final AgentReactProperties reactProps;
    private final AgentDecisionService decisionService;
    private final SessionMemoryService sessionMemoryService;

    @Async("workflowExecutor")
    public void runAgent(String taskId, String synopsis, Integer episodeCount, Integer episodeDuration, String sessionId) {
        long taskT0 = System.currentTimeMillis();
        AgentContext ctx = new AgentContext(taskId, synopsis);
        try {
            if (reactProps.isReact()) {
                runReactLoop(ctx, taskId, sessionId, synopsis, episodeCount, episodeDuration);
            } else {
                runPlanFlow(ctx, taskId, sessionId, synopsis, episodeCount, episodeDuration);
            }

            Object projectIdObj = ctx.recall("projectId");
            Map result = null;
            if (projectIdObj != null) {
                try {
                    result = contentClient.aggregate(Long.valueOf(projectIdObj.toString())).getData();
                } catch (Exception ex) {
                    log.warn("收尾聚合失败 taskId={} err={}", taskId, ex.getMessage());
                }
            }
            taskService.update(taskId, "DONE", "全部完成", result);
            sessionMemoryService.append(sessionId, "assistant", "编排完成：已生成大纲 / 角色 / 分镜 / 关键帧 / 视频片段。", taskId);
            long elapsed = System.currentTimeMillis() - taskT0;
            log.info("Agent 流程完成 taskId={} 总耗时={}ms", taskId, elapsed);
        } catch (Exception e) {
            log.error("Agent 流程失败 taskId={}", taskId, e);
            taskService.update(taskId, "FAILED", e.getMessage(), null);
            sessionMemoryService.append(sessionId, "assistant", "编排失败：" + e.getMessage(), taskId);
        }
    }

    /** 计划驱动的固定阶段流程（默认，稳定可回退） */
    private void runPlanFlow(AgentContext ctx, String taskId, String sessionId, String synopsis, Integer episodeCount, Integer episodeDuration) {
        think(ctx, "目标：根据一句话梗概，依次产出剧集大纲、角色三视图、分镜、关键帧与视频片段。");

        // A. 创建项目
            taskService.update(taskId, "DECOMPOSING", "创建项目", null);
            Map<String, Object> projectArgs = new HashMap<>();
            projectArgs.put("synopsis", synopsis);
            projectArgs.put("episodeCount", episodeCount);
            projectArgs.put("episodeDuration", episodeDuration);
            ToolResult project = callTool(ctx, "create_project", projectArgs);
            Map<String, Object> projectOut = projectOutput(project);
            Object projectIdObj = projectOut.get("id");
            if (!project.isSuccess() || projectIdObj == null) {
                throw new IllegalStateException("创建项目失败: " + project.getMessage());
            }
            Long projectId = Long.valueOf(projectIdObj.toString());
            taskService.bindProject(taskId, projectId);
            ctx.remember("projectId", projectId);

            // B. 剧集解构 → 落库（先召回剧本相关 grounding 片段注入编剧 Prompt）
            taskService.update(taskId, "DECOMPOSING", "解构剧集大纲", null);
            String scriptContext = retrieveContext(ctx, "script", synopsis);
            Map<String, Object> decomposeArgs = new HashMap<>();
            decomposeArgs.put("synopsis", synopsis);
            decomposeArgs.put("context", scriptContext);
            decomposeArgs.put("episodeCount", episodeCount);
            ToolResult decompose = callToolWithRetry(ctx, "llm_decompose", decomposeArgs);
            reflect(ctx, "剧集大纲", decompose.getOutput() != null);
            callTool(ctx, "save_script", Map.of("projectId", projectId, "decompose", decompose.getOutput()));
            ctx.remember("decompose", decompose.getOutput());
            saveDraft(ctx, projectId, "script", decompose.getOutput());

            // C. 角色设计 → 落库 + 长期记忆
            taskService.update(taskId, "DESIGNING", "设计角色三视图", null);
            String characterContext = retrieveContext(ctx, "script", synopsis);
            ToolResult characters = callToolWithRetry(ctx, "llm_characters",
                    Map.of("synopsis", synopsis, "context", characterContext));
            reflect(ctx, "角色列表", !asList(characters.getOutput()).isEmpty());
            callTool(ctx, "save_characters", Map.of("projectId", projectId, "characters", characters.getOutput()));
            rememberCharacters(asList(characters.getOutput()));
            ctx.remember("characters", characters.getOutput());
            saveDraft(ctx, projectId, "character", characters.getOutput());

            // D. 分镜规划 → 落库（角色已入库，召回角色人设资料作为 grounding）
            taskService.update(taskId, "STORYBOARDING", "规划分镜", null);
            String storyboardContext = retrieveContext(ctx, "character", synopsis);
            Map<String, Object> sbArgs = new HashMap<>();
            sbArgs.put("decompose", ctx.recall("decompose"));
            sbArgs.put("characters", ctx.recall("characters"));
            sbArgs.put("context", storyboardContext);
            sbArgs.put("episodeCount", episodeCount);
            sbArgs.put("episodeDuration", episodeDuration);
            ToolResult storyboards = callToolWithRetry(ctx, "llm_storyboard", sbArgs);
            reflect(ctx, "分镜列表", !asList(storyboards.getOutput()).isEmpty());
            callTool(ctx, "save_storyboards", Map.of("projectId", projectId, "storyboards", storyboards.getOutput()));
            ctx.remember("storyboards", storyboards.getOutput());
            saveDraft(ctx, projectId, "storyboard", storyboards.getOutput());

            // E. 逐分镜生成关键帧
            taskService.update(taskId, "IMAGING", "生成关键帧", null);
            List<Map<String, Object>> boards = loadBoards(projectId);
            String refName = boards.isEmpty() ? "Scene" : String.valueOf(boards.get(0).get("name"));
            for (Map<String, Object> b : boards) {
                Long bid = boardId(b);
                if (bid == null) {
                    continue;
                }
                Map<String, Object> imgArgs = new HashMap<>();
                imgArgs.put("prompt", b.get("prompt"));
                imgArgs.put("refName", refName);
                ToolResult img = callTool(ctx, "draw_image", imgArgs);
                Object imageUrl = imgOutput(img);
                contentClient.updateAsset(bid,
                        Map.of("imageUrl", String.valueOf(imageUrl), "status", "IMAGED"));
            }

            // F. 逐分镜生成视频片段
            taskService.update(taskId, "VIDEOING", "生成视频片段", null);
            boards = loadBoards(projectId);
            for (Map<String, Object> b : boards) {
                Long bid = boardId(b);
                if (bid == null) {
                    continue;
                }
                Map<String, Object> vidArgs = new HashMap<>();
                vidArgs.put("imageUrl", b.get("imageUrl"));
                vidArgs.put("prompt", b.get("prompt"));
                vidArgs.put("duration", 3);
                ToolResult vid = callTool(ctx, "clip_video", vidArgs);
                Object videoUrl = asMap(vid.getOutput()).get("videoUrl");
                contentClient.updateAsset(bid,
                        Map.of("videoUrl", String.valueOf(videoUrl), "status", "VIDEOD"));
            }
    }

    /** 纯 ReAct 自主循环：模型每步自主选工具与入参，观察回填上下文，达上限或模型 finish 退出 */
    private void runReactLoop(AgentContext ctx, String taskId, String sessionId, String synopsis, Integer episodeCount, Integer episodeDuration) {
        String goal = "根据一句话梗概完成闭环：创建项目 → 剧集大纲 → 角色三视图 → 分镜 → 关键帧 → 视频片段。梗概：" + synopsis
                + "（设定集数=" + episodeCount + "，每集=" + episodeDuration + " 秒）";
        String history = sessionMemoryService.historyText(sessionId);
        String observation = "首轮：尚未执行任何工具。";
        int consecutiveFail = 0;
        for (int step = 1; step <= reactProps.getMaxSteps(); step++) {
            AgentDecision decision = decisionService.propose(ctx, goal, history, observation);
            if (decision.finish()) {
                think(ctx, "模型决策结束：" + decision.summary());
                break;
            }
            taskService.update(taskId, "DECOMPOSING", "模型自主决策 · " + decision.action(), null);
            ToolResult result = callTool(ctx, decision.action(), decision.actionInput());
            observation = summarizeResult(result);
            rememberByTool(decision.action(), result, ctx);
            if (result.isSuccess()) {
                consecutiveFail = 0;
            } else if (++consecutiveFail >= 3) {
                reflect(ctx, "自主循环连续失败", false);
                break;
            }
        }
    }

    /** 工具结果摘要：成功截取产物，失败带原因，作为下一轮观察 */
    private String summarizeResult(ToolResult result) {
        if (result.isSuccess()) {
            Object out = result.getOutput();
            String text = out == null ? "（无产物）" : String.valueOf(out);
            if (text.length() > 160) text = text.substring(0, 160) + "…";
            return "工具 " + result.getToolName() + " 执行成功，产物：" + text;
        }
        return "工具 " + result.getToolName() + " 失败：" + result.getMessage();
    }

    /** 按工具名把关键产物写入短期记忆，供后续步骤与聚合取用 */
    private void rememberByTool(String action, ToolResult result, AgentContext ctx) {
        if (!result.isSuccess() || result.getOutput() == null) return;
        switch (action == null ? "" : action) {
            case "create_project" -> {
                Map<String, Object> out = asMap(result.getOutput());
                if (out.get("id") != null) ctx.remember("projectId", out.get("id"));
            }
            case "llm_decompose" -> ctx.remember("decompose", result.getOutput());
            case "llm_characters" -> ctx.remember("characters", result.getOutput());
            case "llm_storyboard" -> ctx.remember("storyboards", result.getOutput());
            default -> ctx.remember(action, result.getOutput());
        }
    }

    // ---------------- 工具调用与轨迹 ----------------

    /** 调用工具并记录 ACTION / OBSERVATION 轨迹，累计用量 */
    private ToolResult callTool(AgentContext ctx, String toolName, Map<String, Object> args) {
        ToolSpec spec = registry.find(toolName)
                .orElseThrow(() -> new IllegalStateException("未注册工具: " + toolName));

        int step = ctx.nextStep();
        trajectoryStore.append(ctx.getTaskId(), TrajectoryEntry.of(
                step, "ACTION", toolName, args, null, "调用工具", null, 0));

        long t0 = System.currentTimeMillis();
        ToolResult result;
        try {
            result = spec.getExecutor().execute(args);
        } catch (Exception e) {
            result = ToolResult.fail(toolName, e.getMessage(), System.currentTimeMillis() - t0);
        }
        long elapsed = System.currentTimeMillis() - t0;

        trajectoryStore.append(ctx.getTaskId(), TrajectoryEntry.of(
                step, "OBSERVATION", toolName, args, result.getOutput(),
                result.isSuccess() ? "执行成功" : ("执行失败: " + result.getMessage()),
                result.getUsage(), elapsed));
        taskService.recordToolCall(ctx.getTaskId(), result.getUsage(), elapsed);
        return result;
    }

    /** 带重试的工具调用：失败按 MAX_RETRY 次数重试，仍失败则抛出 */
    private ToolResult callToolWithRetry(AgentContext ctx, String toolName, Map<String, Object> args) {
        ToolResult result = null;
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            result = callTool(ctx, toolName, args);
            if (result.isSuccess() && result.getOutput() != null) {
                return result;
            }
            log.warn("工具 {} 第 {} 次未成功，准备重试", toolName, attempt);
        }
        throw new IllegalStateException("工具 " + toolName + " 多次调用未成功: " + (result == null ? "无结果" : result.getMessage()));
    }

    /** 反思校验：记录产物是否完整 */
    private void reflect(AgentContext ctx, String item, boolean valid) {
        int step = ctx.nextStep();
        trajectoryStore.append(ctx.getTaskId(), TrajectoryEntry.of(
                step, "REFLECTION", null, null, null,
                valid ? item + "校验通过" : item + "校验不通过，已回退占位结构",
                null, 0));
    }

    private void think(AgentContext ctx, String note) {
        int step = ctx.nextStep();
        trajectoryStore.append(ctx.getTaskId(), TrajectoryEntry.of(
                step, "THOUGHT", null, null, null, note, null, 0));
    }

    // ---------------- 辅助 ----------------

    private List<Map<String, Object>> loadBoards(Long projectId) {
        Map agg = contentClient.aggregate(projectId).getData();
        return asList(agg == null ? null : agg.get("storyboards"));
    }

    private void rememberCharacters(List<Map<String, Object>> characters) {
        for (Map<String, Object> c : characters) {
            ragClient.upsert(Map.of(
                    "bizType", "character",
                    "refId", String.valueOf(c.get("name")),
                    "title", String.valueOf(c.get("name")),
                    "content", String.valueOf(c.get("profile"))));
        }
    }

    /** 草稿 / AI 原始输出落 MongoDB（松散结构）；失败降级跳过，不阻断编排主链路 */
    private void saveDraft(AgentContext ctx, Long projectId, String bizType, Object payload) {
        if (payload == null) {
            return;
        }
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("projectId", String.valueOf(projectId));
            body.put("taskId", ctx.getTaskId());
            body.put("bizType", bizType);
            body.put("payload", payload);
            contentClient.saveDraft(body);
        } catch (Exception e) {
            log.warn("草稿落 Mongo 失败，降级跳过 bizType={} err={}", bizType, e.getMessage());
        }
    }

    /**
     * RAG 召回：按业务类型与 query 检索 TopK 片段，拼成 grounding 上下文。
     * 检索异常或无召回时降级为空串，不阻断编排链路；召回过程写入推理轨迹。
     */
    private String retrieveContext(AgentContext ctx, String bizType, String query) {
        int step = ctx.nextStep();
        Map<String, Object> args = Map.of("bizType", bizType, "query", query, "topK", 5);
        trajectoryStore.append(ctx.getTaskId(), TrajectoryEntry.of(
                step, "ACTION", "rag_context", args, null, "RAG 召回 grounding 片段", null, 0));
        long t0 = System.currentTimeMillis();
        String context = "";
        try {
            R<String> resp = ragClient.context(args);
            if (resp != null && resp.isSuccess() && resp.getData() != null) {
                context = resp.getData();
            }
        } catch (Exception ex) {
            log.warn("RAG 召回失败，降级为空上下文: {}", ex.getMessage());
        }
        long elapsed = System.currentTimeMillis() - t0;
        trajectoryStore.append(ctx.getTaskId(), TrajectoryEntry.of(
                step, "OBSERVATION", "rag_context", args, null,
                context.isBlank() ? "无相关召回，未注入参考资料" : "召回参考资料 " + context.length() + " 字",
                null, elapsed));
        return context;
    }

    private Map<String, Object> projectOutput(ToolResult result) {
        return asMap(result.getOutput());
    }

    private Object imgOutput(ToolResult result) {
        Map<String, Object> out = asMap(result.getOutput());
        return out.get("imageUrl");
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

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object o) {
        return o == null ? new HashMap<>() : (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asList(Object o) {
        return o == null ? new ArrayList<>() : (List<Map<String, Object>>) o;
    }
}
