package com.videogenagent.workflow.agent;

import lombok.Data;

import java.util.Map;

/**
 * 单次模型调用的用量快照（成本观测）。
 * 从 llm 响应里的 usage Map 构造，跨服务不引用 llm 模块类。
 */
@Data
public class UsageSnapshot {

    private String model;
    private long promptTokens;
    private long completionTokens;
    private long totalTokens;
    private long elapsedMs;

    public static UsageSnapshot fromMap(Map<?, ?> usage) {
        UsageSnapshot u = new UsageSnapshot();
        if (usage == null) {
            return u;
        }
        u.model = str(usage.get("model"));
        u.promptTokens = num(usage.get("promptTokens"));
        u.completionTokens = num(usage.get("completionTokens"));
        u.totalTokens = num(usage.get("totalTokens"));
        u.elapsedMs = num(usage.get("elapsedMs"));
        return u;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static long num(Object o) {
        if (o == null) return 0L;
        if (o instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(String.valueOf(o));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
