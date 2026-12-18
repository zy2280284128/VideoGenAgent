package com.videogenagent.llm.provider;

import com.videogenagent.llm.dto.ChatResult;

import java.util.List;

/**
 * 大模型适配层：对话 / 向量化。
 * 后续更换模型厂商或本地模型，只新增实现，不改业务编排。
 */
public interface LlmProvider {

    /**
     * 对话补全。
     *
     * @param messages 消息列表（system + few-shot + user）
     * @param deep     true 走高质量大模型（慢、占内存），false 走轻量模型（快）
     * @return 模型文本 + 本次调用用量
     */
    ChatResult chat(List<Message> messages, boolean deep);

    /**
     * 文本向量化。
     *
     * @param texts 文本列表
     * @return 向量列表，维度与向量模型一致（bge-m3 = 1024）
     */
    List<List<Double>> embed(List<String> texts);
}
