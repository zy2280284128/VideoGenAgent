package com.videogenagent.rag.service;

import com.videogenagent.common.api.R;
import com.videogenagent.rag.client.RagLlmClient;
import com.videogenagent.rag.config.RagProperties;
import com.videogenagent.rag.dto.HitDTO;
import com.videogenagent.rag.store.ChunkDoc;
import com.videogenagent.rag.store.VectorStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * RAG 检索服务：入库（切分 → 向量化 → 落库）与相似度检索（元数据过滤 → 阈值 → TopK）。
 *
 * <p>应用点：
 * <ul>
 *   <li>Chunking：长文本按重叠窗口切分后逐条入库；</li>
 *   <li>Metadata Filter：按 bizType 过滤，避免跨业务召回；</li>
 *   <li>阈值过滤：丢弃相似度低于 minScore 的弱相关片段；</li>
 *   <li>Grounding：buildContext 把召回片段拼成上下文，供编剧 Prompt 引用，降低幻觉。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagService {

    private final VectorStore vectorStore;
    private final RagLlmClient llmClient;
    private final ChunkService chunkService;
    private final RagProperties props;

    /** 入库一条知识：先切分，再逐片段向量化落库（后端 pgvector / Milvus 由配置决定） */
    public void upsert(String bizType, String refId, String title, String content) {
        List<String> chunks = chunkService.chunk(content);
        if (chunks.isEmpty()) {
            throw new IllegalStateException("待入库内容为空，无法入库");
        }
        List<List<Double>> vectors = embed(chunks);
        if (vectors.isEmpty()) {
            log.warn("向量化为空，跳过本次入库 bizType={} refId={}", bizType, refId);
            return;
        }
        for (int i = 0; i < chunks.size(); i++) {
            vectorStore.upsert(new ChunkDoc(bizType, refId, title, chunks.get(i), i, vectors.get(i)));
        }
    }

    /**
     * 混合检索 TopK：向量召回扩大候选池 → 关键词命中与向量分加权融合 → 重排截断。
     * 纯向量易漏掉字面强匹配的片段，叠加关键词打分可提升命中率；权重在 {@link RagProperties.Search} 可调。
     */
    public List<HitDTO> search(String bizType, String query, int topK) {
        List<List<Double>> vectors = embed(List.of(query));
        if (vectors.isEmpty()) {
            return List.of();
        }
        int limit = topK <= 0 ? props.getSearch().getTopK() : topK;
        double minScore = props.getSearch().getMinScore();
        int factor = Math.max(1, props.getSearch().getCandidateFactor());
        int candidateK = Math.max(limit, limit * factor);

        List<HitDTO> candidates = vectorStore.search(bizType, vectors.get(0), candidateK, minScore);
        if (candidates.isEmpty()) {
            return List.of();
        }

        double wVec = props.getSearch().getVectorWeight();
        double wKw = props.getSearch().getKeywordWeight();
        for (HitDTO h : candidates) {
            double vec = h.getScore() == null ? 0 : h.getScore();
            double kw = keywordScore(query, h.getTitle(), h.getContent());
            // 混合分：向量语义相关 + 字面关键词命中叠加
            h.setScore(wVec * vec + wKw * kw);
        }
        candidates.sort(Comparator.comparingDouble(HitDTO::getScore).reversed());
        return candidates.size() > limit ? candidates.subList(0, limit) : candidates;
    }

    /** 关键词命中分：query 字符在标题/正文的覆盖率，标题命中权重更高；返回 0~1 */
    private double keywordScore(String query, String title, String content) {
        String q = clean(query);
        if (q.isEmpty()) {
            return 0;
        }
        double titleHit = clean(title).isEmpty() ? 0 : (double) overlap(q, clean(title)) / q.length();
        double contentHit = clean(content).isEmpty() ? 0 : (double) overlap(q, clean(content)) / q.length();
        return Math.min(1.0, 0.6 * titleHit + 0.4 * contentHit);
    }

    /** query 字符集合与文本字符集合的交集数量 */
    private int overlap(String query, String text) {
        Set<Character> qSet = new HashSet<>();
        for (char c : query.toCharArray()) {
            qSet.add(c);
        }
        Set<Character> tSet = new HashSet<>();
        for (char c : text.toCharArray()) {
            tSet.add(c);
        }
        qSet.retainAll(tSet);
        return qSet.size();
    }

    private String clean(String s) {
        return s == null ? "" : s.toLowerCase().replaceAll("[\\s\\p{Punct}]", "");
    }

    /**
     * 构造 grounding 上下文：把召回片段拼成可直接塞进 Prompt 的文本。
     * 无召回时返回空串，调用方据此决定是否引用知识库。
     */
    public String buildContext(String bizType, String query, int topK) {
        List<HitDTO> hits = search(bizType, query, topK);
        if (hits.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (HitDTO h : hits) {
            sb.append("【").append(h.getTitle()).append("】").append(h.getContent()).append("\n");
        }
        return sb.toString().strip();
    }

    private List<List<Double>> embed(List<String> texts) {
        try {
            R<List<List<Double>>> resp = llmClient.embed(Map.of("texts", texts));
            return resp.getData() == null ? List.of() : resp.getData();
        } catch (Exception ex) {
            log.error("向量化失败，检索降级为空: {}", ex.getMessage());
            return List.of();
        }
    }
}
