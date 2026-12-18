package com.videogenagent.workflow.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Agent 编排模式配置。
 *
 * <p>{@code mode=plan}（默认）：计划驱动的固定阶段流程，工具由阶段计划选定，行为稳定可回退；
 * {@code mode=react}：纯 ReAct 自主循环，模型每步从工具清单自主选工具与入参，达 {@code maxSteps} 上限退出。
 */
@Data
@ConfigurationProperties(prefix = "agent.react")
public class AgentReactProperties {

    /** 编排模式：plan=固定计划流程；react=模型自主决策循环 */
    private String mode = "plan";

    /** ReAct 循环最大步数，防止模型空转 */
    private int maxSteps = 12;

    public boolean isReact() {
        return "react".equalsIgnoreCase(mode);
    }
}
