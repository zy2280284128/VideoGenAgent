package com.videogenagent.workflow.agent;

import lombok.Data;

/**
 * 工具执行结果：状态 + 产物 + 用量 + 备注。
 */
@Data
public class ToolResult {

    /** 是否执行成功 */
    private boolean success;

    /** 工具名 */
    private String toolName;

    /** 结构化产物（可序列化进轨迹/落库） */
    private Object output;

    /** 备注/反思说明（失败原因、校验结论等） */
    private String message;

    /** 本次调用耗时（毫秒） */
    private long elapsedMs;

    /** 模型用量快照（非模型类工具为 null） */
    private UsageSnapshot usage;

    public static ToolResult ok(String toolName, Object output, UsageSnapshot usage, long elapsedMs) {
        ToolResult r = new ToolResult();
        r.success = true;
        r.toolName = toolName;
        r.output = output;
        r.usage = usage;
        r.elapsedMs = elapsedMs;
        return r;
    }

    public static ToolResult fail(String toolName, String message, long elapsedMs) {
        ToolResult r = new ToolResult();
        r.success = false;
        r.toolName = toolName;
        r.message = message;
        r.elapsedMs = elapsedMs;
        return r;
    }
}
