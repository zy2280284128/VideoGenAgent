package com.videogenagent.rag.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RAG 可调参数：切分策略 + 检索阈值。
 */
@Data
@ConfigurationProperties(prefix = "rag")
public class RagProperties {

    private Chunk chunk = new Chunk();
    private Search search = new Search();

    @Data
    public static class Chunk {
        /** 每个片段最大字符数 */
        private int size = 200;
        /** 相邻片段重叠字符数，避免语义被切断 */
        private int overlap = 40;
    }

    @Data
    public static class Search {
        /** 返回 TopK */
        private int topK = 5;
        /** 余弦相似度下限（0~1），低于阈值的召回丢弃 */
        private double minScore = 0.3;
        /** 向量召回在混合分中的权重（与 keywordWeight 之和建议为 1） */
        private double vectorWeight = 0.7;
        /** 关键词命中在混合分中的权重 */
        private double keywordWeight = 0.3;
        /** 重排前召回候选倍数：先取 topK * candidateFactor 条候选再混合排序 */
        private int candidateFactor = 2;
    }
}
