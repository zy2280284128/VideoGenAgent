package com.videogenagent.llm.dto;

import lombok.Data;

/**
 * Provider 层对话结果：模型文本 + 本次调用用量。
 */
@Data
public class ChatResult {

    /** 模型原始文本（已剥离思考过程/代码围栏） */
    private String content;

    /** 用量与耗时 */
    private LlmUsage usage;

    public static ChatResult of(String content, LlmUsage usage) {
        ChatResult r = new ChatResult();
        r.content = content;
        r.usage = usage;
        return r;
    }
}
