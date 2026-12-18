package com.videogenagent.llm.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.videogenagent.llm.config.LlmProperties;
import com.videogenagent.llm.dto.ChatResult;
import com.videogenagent.llm.dto.LlmUsage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 内网 Ollama 实现：对话走 /api/chat，向量化走 /api/embed。
 * 从响应采集 prompt/输出 token 与耗时，供成本观测。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "llm.provider", havingValue = "ollama")
public class OllamaLlmProvider implements LlmProvider {

    private final RestClient ollamaRestClient;
    private final LlmProperties props;

    @Override
    public ChatResult chat(List<Message> messages, boolean deep) {
        String model = deep ? props.getOllama().getDeepModel() : props.getOllama().getChatModel();
        Map<String, Object> options = Map.of(
                "num_ctx", props.getOllama().getNumCtx(),
                "temperature", props.getOllama().getTemperature(),
                "num_predict", props.getOllama().getMaxTokens()
        );
        Map<String, Object> body = Map.of(
                "model", model,
                "messages", messages,
                "stream", false,
                "options", options
        );

        long t0 = System.currentTimeMillis();
        JsonNode resp = ollamaRestClient.post()
                .uri("/api/chat")
                .body(body)
                .retrieve()
                .body(JsonNode.class);
        long elapsed = System.currentTimeMillis() - t0;

        String content = resp == null ? "" : resp.path("message").path("content").asText("");
        long promptTokens = resp == null ? 0 : resp.path("prompt_eval_count").asLong(0);
        long completionTokens = resp == null ? 0 : resp.path("eval_count").asLong(0);

        LlmUsage usage = new LlmUsage();
        usage.setModel(model);
        usage.setPromptTokens(promptTokens);
        usage.setCompletionTokens(completionTokens);
        usage.setTotalTokens(promptTokens + completionTokens);
        usage.setElapsedMs(elapsed);

        log.debug("Ollama chat model={} 输出长度={} tokens={} 耗时={}ms", model, content.length(), completionTokens, elapsed);
        return ChatResult.of(stripThink(content), usage);
    }

    @Override
    public List<List<Double>> embed(List<String> texts) {
        Map<String, Object> body = Map.of(
                "model", props.getOllama().getEmbedModel(),
                "input", texts
        );
        JsonNode resp = ollamaRestClient.post()
                .uri("/api/embed")
                .body(body)
                .retrieve()
                .body(JsonNode.class);
        List<List<Double>> out = new ArrayList<>();
        if (resp != null) {
            for (JsonNode e : resp.path("embeddings")) {
                List<Double> v = new ArrayList<>();
                e.forEach(n -> v.add(n.asDouble()));
                out.add(v);
            }
        }
        return out;
    }

    /** 剥离 R1 蒸馏模型可能吐出的思考过程 */
    private String stripThink(String s) {
        if (s == null) return "";
        return s.replaceAll("(?s)<think>.*?</think>", "").trim();
    }
}
