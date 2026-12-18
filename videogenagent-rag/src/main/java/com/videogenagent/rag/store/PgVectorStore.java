package com.videogenagent.rag.store;

import com.videogenagent.rag.dto.HitDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * pgvector 向量库实现（默认兜底）。
 *
 * <p>当 {@code rag.store.backend=pgvector}（或缺省）时生效，沿用现有 PostgreSQL + HNSW 余弦检索。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "rag.store.backend", havingValue = "pgvector", matchIfMissing = true)
public class PgVectorStore implements VectorStore {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void upsert(ChunkDoc doc) {
        jdbcTemplate.update(
                "INSERT INTO kb_doc(biz_type, ref_id, title, content, chunk_index, embedding) "
                        + "VALUES (?,?,?,?,?,?::vector)",
                doc.bizType(), doc.refId(), doc.title(), doc.content(), doc.chunkIndex(), toVectorStr(doc.vector()));
    }

    @Override
    public List<HitDTO> search(String bizType, List<Double> queryVec, int topK, double minScore) {
        String vec = toVectorStr(queryVec);
        return jdbcTemplate.query(
                """
                        SELECT ref_id, title, content, chunk_index,
                               1 - (embedding <=> ?::vector) AS score
                        FROM kb_doc
                        WHERE biz_type = ?
                          AND (1 - (embedding <=> ?::vector)) >= ?
                        ORDER BY embedding <=> ?::vector
                        LIMIT ?
                        """,
                (rs, i) -> {
                    HitDTO h = new HitDTO();
                    h.setRefId(rs.getString("ref_id"));
                    h.setTitle(rs.getString("title"));
                    h.setContent(rs.getString("content"));
                    h.setScore(rs.getDouble("score"));
                    h.setChunkIndex(rs.getInt("chunk_index"));
                    return h;
                },
                vec, bizType, vec, minScore, vec, topK);
    }

    private String toVectorStr(List<Double> v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(v.get(i));
        }
        return sb.append("]").toString();
    }
}
