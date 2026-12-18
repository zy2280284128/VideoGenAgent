package com.videogenagent.workflow.agent;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.videogenagent.workflow.client.LlmClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ReAct 决策服务：把工具清单、阶段目标与已累积观察交给模型，由模型自主选择下一步工具与入参。
 *
 * <p>对应 LangChain AgentExecutor / Function Calling 中的“模型选工具”环节：
 * 编排内核只负责执行模型选定的工具并回填观察，不再在代码里写死阶段顺序。
 * 模型不可决策、输出非法或工具未知时，返回兜底决策并记录反思，不抛异常阻断链路。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentDecisionService {

    private final LlmClient llmClient;
    private final ToolRegistry registry;

    /**
     * 请求模型给出下一步决策。
     *
     * @param ctx              会话上下文（短期记忆用于拼装上下文摘要）
     * @param goal             当前阶段目标
     * @param observationRound 最近一轮观察摘要（工具返回的产物/状态）
     */
    public AgentDecision propose(AgentContext ctx, String goal, String history, String observationRound) {
        String system = buildSystemPrompt();
        String user = buildUserPrompt(ctx, goal, history, observationRound);

        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", system));
        messages.add(Map.of("role", "user", "content", user));

        String content;
        try {
            var resp = llmClient.chat(Map.of("messages", messages, "deep", false));
            if (resp == null || !resp.isSuccess() || resp.getData() == null) {
                return AgentDecision.finish("模型暂不可用，结束自主决策");
            }
            Map<?, ?> body = resp.getData();
            Object product = body.get("data");
            content = product instanceof Map<?, ?> p && p.get("content") != null
                    ? String.valueOf(p.get("content")) : "";
        } catch (Exception ex) {
            log.warn("决策调用失败，兜底结束自主决策: {}", ex.getMessage());
            return AgentDecision.finish("决策调用异常: " + ex.getMessage());
        }
        return parse(content);
    }

    /** 系统提示词：工具清单 + 输出 JSON 契约 */
    private String buildSystemPrompt() {
        return """
                你是一个短剧编排 Agent，可以调用下列工具完成“梗概 → 大纲 → 角色 → 分镜 → 关键帧 → 视频片段”的闭环。
                工具清单：
                %s

                每一步只输出一个 JSON 对象，不要输出思考过程以外的文字，格式：
                {"thought":"你这一步的判断","action":"工具名","actionInput":{参数名:参数值},"finish":false}
                当所有产物都已生成并落库后，输出：
                {"finish":true,"summary":"完成情况总结"}
                要求：action 必须取自工具清单；需要的上下文（如 projectId）从当前记忆摘要中取用；参数值缺失时留空对象。""".formatted(registry.describeAll());
    }

    private String buildUserPrompt(AgentContext ctx, String goal, String history, String observationRound) {
        StringBuilder sb = new StringBuilder();
        sb.append("当前目标：").append(goal).append("\n");
        if (history != null && !history.isBlank()) {
            sb.append("历史对话：\n").append(history).append("\n");
        }
        sb.append("当前记忆摘要：\n").append(memorySummary(ctx)).append("\n");
        if (observationRound != null && !observationRound.isBlank()) {
            sb.append("最近一轮观察：\n").append(observationRound).append("\n");
        }
        sb.append("请判断下一步应调用哪个工具。");
        return sb.toString();
    }

    /** 短期记忆摘要：key → 截断值，避免长产物撑爆上下文 */
    private String memorySummary(AgentContext ctx) {
        Map<String, Object> memory = ctx.getMemory();
        if (memory.isEmpty()) {
            return "（暂无已累积产物）";
        }
        StringBuilder sb = new StringBuilder();
        memory.forEach((k, v) -> {
            String text = v == null ? "" : String.valueOf(v);
            if (text.length() > 120) {
                text = text.substring(0, 120) + "…";
            }
            sb.append("- ").append(k).append("：").append(text).append("\n");
        });
        return sb.toString().strip();
    }

    /** 容错解析决策 JSON；非法输入按结束决策处理 */
    private AgentDecision parse(String content) {
        try {
            String t = stripFence(content);
            int s = t.indexOf('{');
            int e = t.lastIndexOf('}');
            if (s < 0 || e <= s) {
                return AgentDecision.finish("模型未输出可解析决策");
            }
            JSONObject obj = JSONUtil.parseObj(t.substring(s, e + 1));
            boolean finish = obj.getBool("finish", false);
            if (finish) {
                return AgentDecision.finish(obj.getStr("summary", "任务完成"));
            }
            String action = obj.getStr("action", "").trim();
            if (action.isEmpty() || registry.find(action).isEmpty()) {
                return AgentDecision.finish("未识别到有效工具，结束自主决策");
            }
            Map<String, Object> input = new LinkedHashMap<>();
            Object ai = obj.getObj("actionInput");
            if (ai instanceof Map<?, ?> m) {
                m.forEach((k, v) -> input.put(String.valueOf(k), v));
            }
            return AgentDecision.action(obj.getStr("thought", ""), action, input);
        } catch (Exception ex) {
            log.warn("决策解析失败: {}", ex.getMessage());
            return AgentDecision.finish("决策解析异常");
        }
    }

    private String stripFence(String text) {
        if (text == null) return "";
        String t = text.trim();
        t = t.replaceAll("(?s)^```(json)?\\s*", "").replaceAll("(?s)```$", "");
        return t.trim();
    }
}
