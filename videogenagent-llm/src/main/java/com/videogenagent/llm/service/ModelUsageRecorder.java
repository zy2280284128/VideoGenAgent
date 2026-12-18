package com.videogenagent.llm.service;

import com.videogenagent.llm.dto.LlmUsage;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 模型用量聚合记录器：进程内按模型分组，统计调用次数、失败次数、token 与平均耗时，
 * 供多模型灰度 / A-B 的成本、延迟、成功率对比看板读取。
 *
 * <p>重启后内存统计清零；跨周期长期趋势以 workflow 任务统计与报表为准，这里聚焦单次会话内的模型对比。
 */
@Component
public class ModelUsageRecorder {

    private final Map<String, Stat> stats = new ConcurrentHashMap<>();

    /** 记录一次模型调用；success=false 计入失败，usage 可能为离线兜底零值 */
    public void record(LlmUsage usage, boolean success) {
        String model = usage == null || usage.getModel() == null || usage.getModel().isBlank()
                ? "unknown" : usage.getModel();
        Stat s = stats.computeIfAbsent(model, k -> new Stat());
        s.calls.incrementAndGet();
        if (!success) {
            s.failures.incrementAndGet();
        }
        if (usage != null) {
            s.promptTokens.addAndGet(usage.getPromptTokens());
            s.completionTokens.addAndGet(usage.getCompletionTokens());
            s.totalTokens.addAndGet(usage.getTotalTokens());
            s.elapsedMs.addAndGet(usage.getElapsedMs());
        }
        s.lastTs = System.currentTimeMillis();
    }

    /** 快照：按模型返回聚合指标，平均耗时为调用次数加权 */
    public List<Map<String, Object>> snapshot() {
        List<Map<String, Object>> out = new ArrayList<>();
        stats.forEach((model, s) -> {
            Map<String, Object> row = new ConcurrentHashMap<>();
            long calls = s.calls.get();
            row.put("model", model);
            row.put("calls", calls);
            row.put("failures", s.failures.get());
            row.put("successRate", calls == 0 ? 0 : (double) (calls - s.failures.get()) / calls);
            row.put("promptTokens", s.promptTokens.get());
            row.put("completionTokens", s.completionTokens.get());
            row.put("totalTokens", s.totalTokens.get());
            row.put("avgElapsedMs", calls == 0 ? 0 : s.elapsedMs.get() / calls);
            row.put("lastTs", s.lastTs);
            out.add(row);
        });
        return out;
    }

    private static class Stat {
        final AtomicLong calls = new AtomicLong();
        final AtomicLong failures = new AtomicLong();
        final AtomicLong promptTokens = new AtomicLong();
        final AtomicLong completionTokens = new AtomicLong();
        final AtomicLong totalTokens = new AtomicLong();
        final AtomicLong elapsedMs = new AtomicLong();
        volatile long lastTs;
    }
}
