package com.videogenagent.llm.provider;

import com.videogenagent.llm.dto.ChatResult;
import com.videogenagent.llm.dto.LlmUsage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 离线占位实现：不依赖内网模型，用模板 / 确定性伪向量把链路跑通。
 * 接入真实 Ollama 后，切换 llm.provider=ollama 即可。
 */
@Component
@ConditionalOnProperty(name = "llm.provider", havingValue = "mock", matchIfMissing = true)
public class MockLlmProvider implements LlmProvider {

    public static final int MOCK_DIM = 1024;

    @Override
    public ChatResult chat(List<Message> messages, boolean deep) {
        String last = messages == null ? ""
                : messages.stream().reduce((a, b) -> b).map(Message::content).orElse("");
        String content = "【Mock 模型输出】已收到输入：" + last + "。切换 llm.provider=ollama 后由内网 DeepSeek 生成真实内容。";
        return ChatResult.of(content, LlmUsage.zero("mock"));
    }

    @Override
    public List<List<Double>> embed(List<String> texts) {
        List<List<Double>> out = new ArrayList<>();
        for (String t : texts) {
            List<Double> v = new ArrayList<>(MOCK_DIM);
            int h = t == null ? 0 : t.hashCode();
            for (int i = 0; i < MOCK_DIM; i++) {
                v.add(Math.sin(h + i));
            }
            out.add(v);
        }
        return out;
    }
}
