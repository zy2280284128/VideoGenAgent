package com.videogenagent.llm.dto;

import lombok.Data;

/**
 * 单次大模型调用的用量与耗时（成本观测基础数据）。
 * 字段对应 Ollama 响应：prompt_eval_count / eval_count / eval_duration。
 */
@Data
public class LlmUsage {

    /** 输入 token 数 */
    private long promptTokens;

    /** 输出 token 数 */
    private long completionTokens;

    /** 总 token 数 */
    private long totalTokens;

    /** 实际调用的模型名 */
    private String model;

    /** 本次调用耗时（毫秒） */
    private long elapsedMs;

    public static LlmUsage zero(String model) {
        LlmUsage u = new LlmUsage();
        u.setModel(model);
        return u;
    }
}
