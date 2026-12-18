package com.videogenagent.rag.store;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.videogenagent.rag.config.VectorStoreProperties;
import com.videogenagent.rag.dto.HitDTO;
import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.DataType;
import io.milvus.v2.common.IndexParam;
import io.milvus.v2.service.collection.request.AddFieldReq;
import io.milvus.v2.service.collection.request.CreateCollectionReq;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.index.request.CreateIndexReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.request.UpsertReq;
import io.milvus.v2.service.vector.request.data.FloatVec;
import io.milvus.v2.service.vector.response.SearchResp;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Milvus 向量库实现（条件装配）。
 *
 * <p>当 {@code rag.store.backend=milvus} 时生效；启动时幂等创建集合与 HNSW 余弦索引并加载，
 * 写入按主键（refId_chunkIndex）幂等覆盖，检索按 biz_type 过滤 + 余弦阈值 + TopK。
 * pgvector 实现作为默认兜底，二者并存便于迁移。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "rag.store.backend", havingValue = "milvus")
public class MilvusVectorStore implements VectorStore {

    private final VectorStoreProperties props;
    private MilvusClientV2 client;
    private final Gson gson = new Gson();

    @PostConstruct
    public void init() {
        String uri = "http://" + props.getHost() + ":" + props.getPort();
        ConnectConfig config = ConnectConfig.builder()
                .uri(uri)
                .token(props.getUsername() + ":" + props.getPassword())
                .build();
        client = new MilvusClientV2(config);
        ensureCollection();
        log.info("[Milvus] connected uri={} collection={} dim={}", uri, props.getCollection(), props.getVectorDim());
    }

    /** 幂等建集合 + 建索引 + 加载到内存。 */
    private void ensureCollection() {
        Boolean exists = client.hasCollection(HasCollectionReq.builder().collectionName(props.getCollection()).build());
        if (Boolean.FALSE.equals(exists)) {
            CreateCollectionReq.CollectionSchema schema = client.createSchema();
            schema.addField(AddFieldReq.builder().fieldName("id").dataType(DataType.VarChar).isPrimaryKey(true).maxLength(64).build());
            schema.addField(AddFieldReq.builder().fieldName("biz_type").dataType(DataType.VarChar).maxLength(64).build());
            schema.addField(AddFieldReq.builder().fieldName("ref_id").dataType(DataType.VarChar).maxLength(64).build());
            schema.addField(AddFieldReq.builder().fieldName("title").dataType(DataType.VarChar).maxLength(256).build());
            schema.addField(AddFieldReq.builder().fieldName("content").dataType(DataType.VarChar).maxLength(2048).build());
            schema.addField(AddFieldReq.builder().fieldName("chunk_index").dataType(DataType.Int64).build());
            schema.addField(AddFieldReq.builder().fieldName("embedding").dataType(DataType.FloatVector).dimension(props.getVectorDim()).build());

            client.createCollection(CreateCollectionReq.builder()
                    .collectionName(props.getCollection())
                    .collectionSchema(schema)
                    .build());

            IndexParam indexParam = IndexParam.builder()
                    .fieldName("embedding")
                    .indexName("embedding_idx")
                    .indexType(IndexParam.IndexType.HNSW)
                    .metricType(IndexParam.MetricType.COSINE)
                    .extraParams(java.util.Map.of("M", 16, "efConstruction", 200))
                    .build();
            client.createIndex(CreateIndexReq.builder()
                    .collectionName(props.getCollection())
                    .indexParams(List.of(indexParam))
                    .build());
            client.loadCollection(io.milvus.v2.service.collection.request.LoadCollectionReq.builder()
                    .collectionName(props.getCollection())
                    .build());
            log.info("[Milvus] collection {} 已创建并加载", props.getCollection());
        } else {
            client.loadCollection(io.milvus.v2.service.collection.request.LoadCollectionReq.builder()
                    .collectionName(props.getCollection())
                    .build());
        }
    }

    @Override
    public void upsert(ChunkDoc doc) {
        JsonObject row = new JsonObject();
        row.addProperty("id", doc.refId() + "_" + doc.chunkIndex());
        row.addProperty("biz_type", doc.bizType());
        row.addProperty("ref_id", doc.refId());
        row.addProperty("title", doc.title());
        row.addProperty("content", doc.content());
        row.addProperty("chunk_index", doc.chunkIndex());
        JsonArray vector = new JsonArray();
        for (Double v : doc.vector()) {
            vector.add(v.floatValue());
        }
        row.add("embedding", vector);

        client.upsert(UpsertReq.builder()
                .collectionName(props.getCollection())
                .data(List.of(row))
                .build());
    }

    @Override
    public List<HitDTO> search(String bizType, List<Double> queryVec, int topK, double minScore) {
        List<Float> floats = new ArrayList<>(queryVec.size());
        for (Double v : queryVec) {
            floats.add(v.floatValue());
        }
        SearchReq searchReq = SearchReq.builder()
                .collectionName(props.getCollection())
                .data(List.of(new FloatVec(floats)))
                .filter("biz_type == \"" + bizType + "\"")
                .topK(topK)
                .metricType(IndexParam.MetricType.COSINE)
                .outputFields(List.of("ref_id", "title", "content", "chunk_index"))
                .build();

        SearchResp resp = client.search(searchReq);
        List<HitDTO> hits = new ArrayList<>();
        if (resp.getSearchResults() == null || resp.getSearchResults().isEmpty()) {
            return hits;
        }
        for (SearchResp.SearchResult result : resp.getSearchResults().get(0)) {
            if (result.getScore() == null || result.getScore() < minScore) {
                continue;
            }
            Map<String, Object> entity = result.getEntity();
            HitDTO hit = new HitDTO();
            hit.setRefId(str(entity.get("ref_id")));
            hit.setTitle(str(entity.get("title")));
            hit.setContent(str(entity.get("content")));
            hit.setScore(result.getScore().doubleValue());
            Object ci = entity.get("chunk_index");
            hit.setChunkIndex(ci == null ? null : Integer.valueOf(String.valueOf(ci)));
            hits.add(hit);
        }
        return hits;
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    @PreDestroy
    public void close() {
        if (client != null) {
            client.close();
        }
    }
}
