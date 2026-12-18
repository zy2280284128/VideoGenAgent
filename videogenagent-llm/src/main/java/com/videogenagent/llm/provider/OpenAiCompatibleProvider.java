package com.videogenagent.llm.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.videogenagent.llm.config.LlmProperties;
import com.videogenagent.llm.dto.ChatResult;
import com.videogenagent.llm.dto.LlmUsage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容协议实现：对接通义千问 / DeepSeek / 文心 / Kimi / 豆包等
 * 提供 Chat Completions + Embeddings 兼容端点的厂商。
 *
 * <p>与 {@link OllamaLlmProvider} 同一套 {@link LlmProvider} 契约，业务编排无感知；
 * 切换 {@code llm.provider=openai} 即走开放模型，密钥由配置中心 / 环境变量注入。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "llm.provider", havingValue = "openai")
public class OpenAiCompatibleProvider implements LlmProvider {

    private final LlmProperties props;

    private RestClient client;

    private RestClient client() {
        if (client == null) {
            LlmProperties.OpenAi cfg = props.getOpenai();
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(Duration.ofSeconds(10));
            factory.setReadTimeout(Duration.ofSeconds(cfg.getTimeoutSeconds()));
            RestClient.Builder builder = RestClient.builder()
                    .baseUrl(cfg.getBaseUrl())
                    .requestFactory(factory);
            if (cfg.getApiKey() != null && !cfg.getApiKey().isBlank()) {
                builder.defaultHeader("Authorization", "Bearer " + cfg.getApiKey());
            }
            client = builder.build();
        }
        return client;
    }

    @Override
    public ChatResult chat(List<Message> messages, boolean deep) {
        LlmProperties.OpenAi cfg = props.getOpenai();
        String model = deep ? cfg.getDeepModel() : cfg.getChatModel();

        List<Map<String, Object>> msgs = new ArrayList<>();
        if (messages != null) {
            for (Message m : messages) {
                Map<String, Object> item = new HashMap<>();
                item.put("role", m.role());
                item.put("content", m.content());
                msgs.add(item);
            }
        }
        Map<String, Object> body = new HashMap<>();
        body.put("model", model);
        body.put("messages", msgs);
        body.put("temperature", cfg.getTemperature());
        body.put("max_tokens", cfg.getMaxTokens());

        long t0 = System.currentTimeMillis();
        JsonNode resp = client().post()
                .uri("/chat/completions")
                .body(body)
                .retrieve()
                .body(JsonNode.class);
        long elapsed = System.currentTimeMillis() - t0;

        String content = "";
        long promptTokens = 0;
        long completionTokens = 0;
        long totalTokens = 0;
        if (resp != null) {
            content = resp.path("choices").path(0).path("message").path("content").asText("");
            JsonNode usage = resp.path("usage");
            promptTokens = usage.path("prompt_tokens").asLong(0);
            completionTokens = usage.path("completion_tokens").asLong(0);
            totalTokens = usage.path("total_tokens").asLong(promptTokens + completionTokens);
        }

        LlmUsage usage = new LlmUsage();
        usage.setModel(model);
        usage.setPromptTokens(promptTokens);
        usage.setCompletionTokens(completionTokens);
        usage.setTotalTokens(totalTokens);
        usage.setElapsedMs(elapsed);

        log.debug("OpenAI chat model={} 输出长度={} tokens={} 耗时={}ms", model, content.length(), totalTokens, elapsed);
        return ChatResult.of(stripThink(content), usage);
    }

    @Override
    public List<List<Double>> embed(List<String> texts) {
        LlmProperties.OpenAi cfg = props.getOpenai();
        Map<String, Object> body = new HashMap<>();
        body.put("model", cfg.getEmbedModel());
        body.put("input", texts == null ? List.of() : texts);

        JsonNode resp = client().post()
                .uri("/embeddings")
                .body(body)
                .retrieve()
                .body(JsonNode.class);

        List<List<Double>> out = new ArrayList<>();
        if (resp != null) {
            for (JsonNode e : resp.path("data")) {
                List<Double> v = new ArrayList<>();
                e.path("embedding").forEach(n -> v.add(n.asDouble()));
                out.add(v);
            }
        }
        return out;
    }

    /** 剥离 R1 / 推理类模型可能吐出的思考过程标签 */
    private String stripThink(String s) {
        if (s == null) return "";
        return s.replaceAll("(?s)<think>.*?</think>", "").trim();
    }
}
