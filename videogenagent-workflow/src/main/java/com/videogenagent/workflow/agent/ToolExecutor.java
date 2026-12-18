package com.videogenagent.workflow.agent;

import java.util.Map;

/**
 * 工具执行器：Function Calling 中真正执行工具逻辑的回调。
 * 入参为模型抽取（或编排阶段传入）的参数表，返回工具执行结果。
 */
@FunctionalInterface
public interface ToolExecutor {

    /**
     * 执行工具。
     *
     * @param args 参数表（工具名 → 参数值）
     * @return 执行结果（含产物、用量、状态）
     * @throws Exception 执行异常由上层 Agent 循环捕获并记录反思
     */
    ToolResult execute(Map<String, Object> args) throws Exception;
}
