package com.videogenagent.workflow.agent;

import com.videogenagent.common.api.R;
import com.videogenagent.workflow.client.AssetClient;
import com.videogenagent.workflow.client.ContentClient;
import com.videogenagent.workflow.client.LlmClient;
import com.videogenagent.workflow.client.RagClient;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

/**
 * 工具装配：把内容/模型/检索/素材四类下游能力封装为 {@link ToolSpec} 注册进 {@link ToolRegistry}。
 *
 * <p>这是 Function Calling 手写实现的核心：每个工具声明名称、用途、参数，
 * 执行器内部通过 Feign 调对应微服务，把产物与用量回填给 Agent 循环。</p>
 */
@Configuration
@RequiredArgsConstructor
public class AgentToolsConfig {

    private final ToolRegistry registry;
    private final ContentClient contentClient;
    private final LlmClient llmClient;
    private final RagClient ragClient;
    private final AssetClient assetClient;

    @PostConstruct
    public void registerTools() {
        // ---- 内容落库 ----
        registry.register(ToolSpec.builder()
                .name("create_project")
                .description("根据一句话梗概创建编剧项目，返回项目 ID")
                .parameters("synopsis: 一句话梗概")
                .executor(args -> {
                    String synopsis = str(args.get("synopsis"));
                    long t0 = System.currentTimeMillis();
                    Map<String, Object> body = new java.util.HashMap<>();
                    body.put("title", truncate(synopsis, 20));
                    body.put("synopsis", synopsis);
                    body.put("episodeCount", args.get("episodeCount"));
                    body.put("episodeDuration", args.get("episodeDuration"));
                    R<Map> resp = contentClient.createProject(body);
                    if (!resp.isSuccess()) {
                        return ToolResult.fail("create_project", resp.getMessage(), System.currentTimeMillis() - t0);
                    }
                    return ToolResult.ok("create_project", resp.getData(), null, System.currentTimeMillis() - t0);
                }).build());

        registry.register(ToolSpec.builder()
                .name("save_script")
                .description("把剧集大纲落库到指定项目")
                .parameters("projectId: 项目ID; decompose: 大纲产物")
                .executor(args -> {
                    long t0 = System.currentTimeMillis();
                    contentClient.saveScript(num(args.get("projectId")), asMap(args.get("decompose")));
                    return ToolResult.ok("save_script", null, null, System.currentTimeMillis() - t0);
                }).build());

        registry.register(ToolSpec.builder()
                .name("save_characters")
                .description("把角色设定列表落库到指定项目")
                .parameters("projectId: 项目ID; characters: 角色列表")
                .executor(args -> {
                    long t0 = System.currentTimeMillis();
                    contentClient.saveCharacters(num(args.get("projectId")), asList(args.get("characters")));
                    return ToolResult.ok("save_characters", null, null, System.currentTimeMillis() - t0);
                }).build());

        registry.register(ToolSpec.builder()
                .name("save_storyboards")
                .description("把分镜列表落库到指定项目")
                .parameters("projectId: 项目ID; storyboards: 分镜列表")
                .executor(args -> {
                    long t0 = System.currentTimeMillis();
                    contentClient.saveStoryboards(num(args.get("projectId")), asList(args.get("storyboards")));
                    return ToolResult.ok("save_storyboards", null, null, System.currentTimeMillis() - t0);
                }).build());

        // ---- 长期记忆（RAG） ----
        registry.register(ToolSpec.builder()
                .name("remember")
                .description("把角色人设/语料写入长期记忆知识库")
                .parameters("bizType: 业务类型; refId: 关联ID; title: 标题; content: 内容")
                .executor(args -> {
                    long t0 = System.currentTimeMillis();
                    ragClient.upsert(Map.of(
                            "bizType", str(args.get("bizType")),
                            "refId", str(args.get("refId")),
                            "title", str(args.get("title")),
                            "content", str(args.get("content"))));
                    return ToolResult.ok("remember", null, null, System.currentTimeMillis() - t0);
                }).build());

        registry.register(ToolSpec.builder()
                .name("recall")
                .description("从长期记忆按相似度召回相关片段")
                .parameters("bizType: 业务类型; query: 检索词; topK: 返回条数")
                .executor(args -> {
                    long t0 = System.currentTimeMillis();
                    R<List<Map<String, Object>>> resp = ragClient.search(Map.of(
                            "bizType", str(args.get("bizType")),
                            "query", str(args.get("query")),
                            "topK", args.get("topK") == null ? 5 : args.get("topK")));
                    if (!resp.isSuccess()) {
                        return ToolResult.fail("recall", resp.getMessage(), System.currentTimeMillis() - t0);
                    }
                    return ToolResult.ok("recall", resp.getData(), null, System.currentTimeMillis() - t0);
                }).build());

        // ---- 素材生成 ----
        registry.register(ToolSpec.builder()
                .name("draw_image")
                .description("根据画面提示词生成关键帧图片，返回图片地址")
                .parameters("prompt: 画面提示词; refName: 参考角色名")
                .executor(args -> {
                    long t0 = System.currentTimeMillis();
                    R<Map<String, String>> resp = assetClient.image(Map.of(
                            "prompt", str(args.get("prompt")),
                            "refName", str(args.get("refName"))));
                    if (!resp.isSuccess()) {
                        return ToolResult.fail("draw_image", resp.getMessage(), System.currentTimeMillis() - t0);
                    }
                    return ToolResult.ok("draw_image", resp.getData(), null, System.currentTimeMillis() - t0);
                }).build());

        registry.register(ToolSpec.builder()
                .name("clip_video")
                .description("根据关键帧与提示词生成视频片段，返回视频地址")
                .parameters("imageUrl: 关键帧地址; prompt: 提示词; duration: 时长(秒)")
                .executor(args -> {
                    long t0 = System.currentTimeMillis();
                    R<Map<String, Object>> resp = assetClient.video(Map.of(
                            "imageUrl", str(args.get("imageUrl")),
                            "prompt", str(args.get("prompt")),
                            "duration", args.get("duration") == null ? 3 : args.get("duration")));
                    if (!resp.isSuccess()) {
                        return ToolResult.fail("clip_video", resp.getMessage(), System.currentTimeMillis() - t0);
                    }
                    return ToolResult.ok("clip_video", resp.getData(), null, System.currentTimeMillis() - t0);
                }).build());

        // ---- 模型结构化产出（带用量） ----
        registry.register(ToolSpec.builder()
                .name("llm_decompose")
                .description("剧集解构：梗概 → 大纲 JSON（可携带 RAG 召回的参考资料）")
                .parameters("synopsis: 一句话梗概; context: RAG grounding 上下文")
                .executor(args -> {
                    Map<String, Object> body = new java.util.HashMap<>();
                    body.put("synopsis", str(args.get("synopsis")));
                    body.put("context", str(args.get("context")));
                    body.put("episodeCount", args.get("episodeCount"));
                    return callLlm(llmClient.decompose(body));
                })
                .build());

        registry.register(ToolSpec.builder()
                .name("llm_characters")
                .description("角色设计：梗概 → 角色三视图 JSON（可携带 RAG 召回的参考资料）")
                .parameters("synopsis: 一句话梗概; context: RAG grounding 上下文")
                .executor(args -> callLlm(llmClient.characters(Map.of(
                        "synopsis", str(args.get("synopsis")),
                        "context", str(args.get("context"))))))
                .build());

        registry.register(ToolSpec.builder()
                .name("llm_storyboard")
                .description("分镜规划：大纲 + 角色 → 分镜列表 JSON（可携带 RAG 召回的角色资料）")
                .parameters("decompose: 大纲; characters: 角色列表; context: RAG grounding 上下文")
                .executor(args -> {
                    Map<String, Object> body = new java.util.HashMap<>();
                    body.put("decompose", asMap(args.get("decompose")));
                    body.put("characters", asList(args.get("characters")));
                    body.put("context", str(args.get("context")));
                    body.put("episodeCount", args.get("episodeCount"));
                    body.put("episodeDuration", args.get("episodeDuration"));
                    return callLlm(llmClient.storyboard(body));
                })
                .build());
    }

    /** 解析模型响应：拆出产物与用量快照 */
    private ToolResult callLlm(R<Map> resp) {
        long t0 = System.currentTimeMillis();
        if (!resp.isSuccess()) {
            return ToolResult.fail("llm", resp.getMessage(), System.currentTimeMillis() - t0);
        }
        Map body = resp.getData();
        Object product = body == null ? null : body.get("data");
        UsageSnapshot usage = UsageSnapshot.fromMap(body == null ? null : (Map) body.get("usage"));
        return ToolResult.ok("llm", product, usage, System.currentTimeMillis() - t0);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object o) {
        return o == null ? Map.of() : (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asList(Object o) {
        return o == null ? List.of() : (List<Map<String, Object>>) o;
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private long num(Object o) {
        if (o == null) return 0L;
        if (o instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(String.valueOf(o));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private String truncate(String s, int width) {
        if (s == null) return "";
        return s.length() <= width ? s : s.substring(0, width);
    }
}
