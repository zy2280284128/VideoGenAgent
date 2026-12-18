package com.videogenagent.rag.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 向量库后端配置。
 *
 * <p>默认 {@code backend=pgvector}，走现有 PostgreSQL 实现；
 * 置 {@code rag.store.backend=milvus} 切换到 Milvus，pgvector 实现作为兜底。
 */
@Data
@ConfigurationProperties(prefix = "rag.store")
public class VectorStoreProperties {

    /** 向量库后端：pgvector / milvus */
    private String backend = "pgvector";

    /** Milvus 集合名（pgvector 下忽略） */
    private String collection = "kb_doc";

    /** 向量维度（bge-m3 = 1024；换嵌入模型需重建集合） */
    private int vectorDim = 1024;

    /** 相似度度量：COSINE / L2 / IP */
    private String metricType = "COSINE";

    /** HNSW 索引参数 */
    private int nlist = 1024;

    /** 检索时探测节点数 */
    private int nprobe = 16;

    /** Milvus gRPC 主机 */
    private String host = "192.168.0.50";

    /** Milvus gRPC 端口 */
    private int port = 19530;

    /** Milvus 用户名 */
    private String username = "root";

    /** Milvus 密码（由配置 / 环境变量注入，不在代码写死） */
    private String password = "";
}
