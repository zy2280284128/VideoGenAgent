package com.videogenagent.llm.dto;

import lombok.Data;

/**
 * 对外接口统一响应：结构化产物 + 本次模型调用用量。
 * 上层（workflow）从 data 取产物，从 usage 汇总 token 成本。
 *
 * @param <T> 结构化产物类型
 */
@Data
public class LlmResponse<T> {

    /** 结构化产物 */
    private T data;

    /** 本次模型调用用量 */
    private LlmUsage usage;

    public static <T> LlmResponse<T> of(T data, LlmUsage usage) {
        LlmResponse<T> r = new LlmResponse<>();
        r.data = data;
        r.usage = usage;
        return r;
    }
}
