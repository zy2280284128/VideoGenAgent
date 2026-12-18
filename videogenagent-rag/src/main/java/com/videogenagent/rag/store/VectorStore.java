package com.videogenagent.rag.store;

import com.videogenagent.rag.dto.HitDTO;

import java.util.List;

/**
 * 向量库抽象：屏蔽 pgvector / Milvus（后续可接 Chroma/FAISS）等底层实现。
 *
 * <p>上层 {@code RagService} 只依赖本接口，切换向量库不改业务检索逻辑；
 * 不同实现通过配置 {@code rag.store=pgvector|milvus} 条件装配。
 */
public interface VectorStore {

    /** 写入一条切片及其向量；同一 refId+chunkIndex 幂等覆盖。 */
    void upsert(ChunkDoc doc);

    /** 向量检索：按 bizType 过滤、相似度阈值过滤，返回 TopK 命中。 */
    List<HitDTO> search(String bizType, List<Double> queryVec, int topK, double minScore);
}
