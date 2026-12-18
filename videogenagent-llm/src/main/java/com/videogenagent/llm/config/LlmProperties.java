package com.videogenagent.llm.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "llm")
public class LlmProperties {

    /** ollama | mock | openai */
    private String provider = "mock";

    private Ollama ollama = new Ollama();

    private OpenAi openai = new OpenAi();

    /** 灰度 / A-B 候选模型清单：按标签预留分流位，主模型由 provider 决定，候选用于选型对比 */
    private List<Candidate> candidates = new ArrayList<>();

    @Data
    public static class Candidate {
        /** 分流标签，如 a / b / cheap / quality */
        private String tag;
        /** 候选 provider（ollama / openai / mock） */
        private String provider;
        /** 轻量对话模型 */
        private String chatModel;
        /** 高质量大模型（deep=true） */
        private String deepModel;
        /** 灰度权重（0-1，预留按比例分流） */
        private double weight = 1;
        /** 是否启用该候选 */
        private boolean enabled = true;
    }

    @Data
    public static class Ollama {
        private String baseUrl;
        private String chatModel;
        private String deepModel;
        private String embedModel;
        private int numCtx = 8192;
        private int maxTokens = 2048;
        private double temperature = 0.6;
        private int timeoutSeconds = 120;
    }

    /**
     * OpenAI 兼容协议接入：通义千问 / DeepSeek / 文心 / Kimi / 豆包等多为同一套
     * Chat Completions + Embeddings 兼容端点，仅 baseUrl / apiKey / model 不同。
     * apiKey 走环境变量或配置中心注入，不在 yml 写死。
     */
    @Data
    public static class OpenAi {
        private String baseUrl;
        private String apiKey;
        private String chatModel;
        private String deepModel;
        private String embedModel;
        private int maxTokens = 2048;
        private double temperature = 0.6;
        private int timeoutSeconds = 120;
    }
}
