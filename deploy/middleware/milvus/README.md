# Milvus 部署与对接说明（P2 向量库规模化）

> 落点：192.168.0.50。本机只做代码。
> 用途：向量数据规模扩大后，替代/并置当前 pgvector；对应岗 B/C 的 Milvus/向量库关键词。
> 现状：RAG 走 pgvector（`kb_doc`，bge-m3 1024 维）。Milvus 接入前先抽 `VectorStore` 接口，业务不感知底层库。

## 一、启动（.50 本机，`deploy/middleware` 目录）

```powershell
# etcd + minio + milvus standalone 一起拉起
docker compose --profile milvus up -d
docker compose ps
```

| 组件 | 地址 | 说明 |
|---|---|---|
| Milvus gRPC | `192.168.0.50:19530` | SDK 接入口；实测鉴权 `root` / `CHANGE_ME` |
| Milvus Metrics | `192.168.0.50:9091` | 监控指标，`/healthz` 200 OK |
| MinIO Console | `http://192.168.0.50:19001` | 对象存储管理（minioadmin / CHANGE_ME） |
| etcd | 容器内网 `milvus-etcd:2379` | 不对外暴露 |

> 实测（2026-12-18）：CSV 标注"未开启鉴权"，但 gRPC 实际要求 token；`root/CHANGE_ME` 可连通，集合 `kb_doc` 1024 维 HNSW COSINE。代码侧 `rag.store.username/password` 已对齐。

> Milvus 镜像体积较大、内存占用高；`.50` 内存不足时先不启用，保留 pgvector。

## 二、集合字段设计（与现有 `kb_doc` / `HitDTO` 对齐）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | VarChar 64（主键） | 分片+序号生成，唯一 |
| `biz_type` | VarChar 32 | 元数据过滤（character / script…） |
| `ref_id` | VarChar 64 | 关联业务实体 |
| `title` | VarChar 256 | 片段标题 |
| `content` | VarChar 2048 | 切片正文 |
| `chunk_index` | Int64 | 片段序号 |
| `embedding` | FloatVector(1024) | bge-m3 向量，余弦相似度 |

索引：HNSW，metric=COSINE，`nlist=1024`，检索 `nprobe=16`。

## 三、后端对接（本机代码工程，`videogenagent-rag`）

### 3.0 已落地的代码骨架（当前默认 pgvector）

rag 模块已铺向量库抽象，**未引入 Milvus SDK、不绑定其类型**，现有 pgvector 闭环不受影响：

| 类 | 职责 |
|---|---|
| `store/ChunkDoc` | 切片文档模型（bizType/refId/title/content/chunkIndex/vector） |
| `store/VectorStore` | 向量库接口：`upsert` / `search`，屏蔽 pgvector / Milvus |
| `store/MilvusVectorStore` | Milvus 实现骨架（预留，未注册 Bean），注释标注建表与收发步骤 |
| `config/VectorStoreProperties` | `rag.store.*` 配置，`backend` 默认 `pgvector` |

切换口径：`.50` Milvus 就绪并按 3.1 引入 SDK 后，补全 `MilvusVectorStore` 真实实现，置 `rag.store.backend=milvus`；后续可把现有 pgvector 逻辑抽成 `PgVectorStore` 实现同一接口。

### 3.1 Maven 依赖

```xml
<dependency>
    <groupId>io.milvus</groupId>
    <artifactId>milvus-sdk-java</artifactId>
    <version>2.4.10</version>
</dependency>
```

### 3.2 配置

并入 `application.yml`（见 `application.yml.snippet`）。

### 3.3 VectorStore 接口（已落地，解耦 pgvector / Milvus）

```java
public interface VectorStore {

    /** 写入一条切片及其向量（vector 含在 ChunkDoc 内） */
    void upsert(ChunkDoc doc);

    /** 向量检索：按 bizType 过滤、相似度阈值过滤，返回 TopK 命中 */
    List<HitDTO> search(String bizType, List<Double> queryVec, int topK, double minScore);
}
```

- `MilvusVectorStore`：已建骨架（预留），接入 SDK 后按第二节 schema 建集合/写向量/检索。
- `PgVectorStore`：待把现有 `RagService` 的 SQL 实现搬迁为该接口实现。
- 后续 `RagService` 只依赖 `VectorStore`，通过配置 `rag.store.backend=pgvector|milvus` 用 `@ConditionalOnProperty` 切换。

### 3.4 Milvus 写入 / 检索骨架（示意）

```java
@Service
@ConditionalOnProperty(name = "rag.store", havingValue = "milvus")
@RequiredArgsConstructor
public class MilvusVectorStore implements VectorStore {

    private final MilvusProps props;
    private MilvusClient client;

    @PostConstruct
    void init() {
        client = new MilvusClientAdapter(MilvusClient.builder()
                .uri("http://" + props.getHost() + ":" + props.getPort())
                .build());
        ensureCollection(); // 集合不存在则按 schema 创建 + 建 HNSW 索引
    }

    @Override
    public List<HitDTO> search(String bizType, List<Double> q, int topK, double minScore) {
        // 1. 表达式过滤 biz_type == "bizType"
        // 2. search 向量字段 embedding，TOPK=topK，COSINE
        // 3. 回填 refId/title/content/chunkIndex，按 score 过滤 minScore
        return List.of();
    }
}
```

## 四、pgvector ↔ Milvus 并存与迁移

- **并存灰度**：`rag.store` 切换；检索可先双写（pgvector 为主、Milvus 为副），比对命中率后再切主。
- **历史数据迁移**：写一个一次性脚本，从 pgvector `kb_doc` 读出 content + embedding，批量 `upsert` 进 Milvus；迁移后校验两边命中条数与 TopK 一致性。
- **维度必须一致**：换嵌入模型时 Milvus 集合需重建（向量维度不同不能复用）。

## 五、验证口径

```powershell
# 端口通
Test-NetConnection 192.168.0.50 -Port 19530

# 后端日志无 "connect milvus failed"；入库一条切片后检索能召回；
# 对比 pgvector 同 query 的 TopK，命中片段应基本一致。
```

## 六、回退

- 停库：`docker compose --profile milvus down`（卷 `etcd-data/minio-data` 保留）。
- 代码侧 `rag.store=pgvector` 即回到现有 pgvector 路径；Milvus 实现类可不加载。
