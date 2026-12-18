package com.videogenagent.workflow.agent;

import java.util.Map;

/**
 * Agent 下一步决策（纯 ReAct 模型自主选工具的决策载体）。
 *
 * @param finish      是否已完成全部任务
 * @param action      选定的工具名（对应 {@link ToolSpec#getName()}）
 * @param actionInput 工具入参（模型填充，缺失由编排层用默认值补齐）
 * @param thought     模型本轮思考（写入推理轨迹）
 * @param summary     finish=true 时的任务总结
 */
public record AgentDecision(boolean finish, String action, Map<String, Object> actionInput,
                            String thought, String summary) {

    public static AgentDecision finish(String summary) {
        return new AgentDecision(true, null, Map.of(), null, summary);
    }

    public static AgentDecision action(String thought, String action, Map<String, Object> input) {
        return new AgentDecision(false, action, input == null ? Map.of() : input, thought, null);
    }
}
