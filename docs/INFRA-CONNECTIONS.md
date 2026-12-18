# 服务端中间件连接信息（192.168.0.50）

> 适用项目：智影短视频编排平台（VideoGenAgent）。
> 分工原则：**服务端中间件集中部署在 192.168.0.50**；本机（192.168.0.103）只保留代码、构建与调试，不在本机安装数据库 / 缓存 / 模型服务。
> 口径：下表地址、端口、库名、账号与密码均来自后端 `application.yml` 实际配置与 2026-12-18 连通实证；如服务端后续改密，以 `.50` 本机配置为准。

## 一、连接信息总表

| 组件 | 地址 / 端口 | 库 / 命名空间 / 集合 | 账号 | 密码 | 用途 |
|---|---|---|---|---|---|
| MySQL | `192.168.0.50:3306` | 库 `video_agent` | `admin` | `CHANGE_ME` | 项目 / 角色 / 分镜结构化元数据 |
| Redis | `192.168.0.50:6379` | workflow `db=1`、content `db=0` | —（密码） | `CHANGE_ME` | 任务状态、轨迹、会话记忆、分布式锁 |
| PostgreSQL + pgvector | `192.168.0.50:5432` | 库 `video_agent_vector`，schema `public`，表 `kb_doc` | `postgres` | `CHANGE_ME` | 向量检索（默认后端），1024 维，COSINE + HNSW |
| Nacos | `192.168.0.50:8848` | namespace `public` | `nacos` | `CHANGE_ME` | 服务注册发现 |
| Ollama | `http://192.168.0.50:11434` | —（内网免密） | — | — | 对话 / 结构化抽取模型；`bge-m3` 向量化（1024 维） |
| MongoDB | `192.168.0.50:27017` | 库 `video_agent`，集合 `drafts` / `templates` | `videoagent` | `CHANGE_ME` | 编排草稿、AI 原始非结构化产物 |
| Milvus | `192.168.0.50:19530`（gRPC）；健康 `http://192.168.0.50:9091/healthz` | 集合 `kb_doc`，1024 维，COSINE + HNSW | `root` | `CHANGE_ME` | 向量库备选后端，可与 pgvector 迁移并存 |
| MinIO | API `http://192.168.0.50:19000`；Console `http://192.168.0.50:19001` | bucket 由 Milvus 托管 | `minioadmin` | `CHANGE_ME` | 对象存储（Milvus 内部存储），后端一般不直连 |
| RocketMQ NameServer | `192.168.0.50:9876` | topic `videogenagent_task` | — | — | 路由发现 |
| RocketMQ Broker | `192.168.0.50:10911` | 生产组 `videogenagent-producer`、消费组 `videogenagent-consumer` | accessKey `videoagent` | secretKey `CHANGE_ME` | 异步任务投递 / 回执 / 重试 / 死信 |
| RocketMQ Dashboard | `http://192.168.0.50:8089` | — | 无口令 | — | 控制台查看 topic / 消费组 / 消息 |

## 二、分组件连接说明

### 2.1 MySQL

- **JDBC 连接串**
  ```
  jdbc:mysql://192.168.0.50:3306/video_agent?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true
  ```
- **账号**：`admin`　**密码**：`CHANGE_ME`
- **库名**：`video_agent`
- **主要表**：`project`、`script`、`character_profile`、`storyboard`（角色表名避开 MySQL 保留字）。
- **客户端连接**：Navicat / DBeaver / MySQL 客户端填主机 `192.168.0.50`、端口 `3306`、上述账号密码，选择库 `video_agent`。

### 2.2 Redis

- **主机 / 端口**：`192.168.0.50:6379`　**密码**：`CHANGE_ME`
- **库划分**：workflow 服务使用 `db=1`（任务 / 轨迹 / 记忆）；content 服务使用 `db=0`。
- **连接示例（Redis CLI）**
  ```
  redis-cli -h 192.168.0.50 -p 6379 -a CHANGE_ME -n 1
  ```
- **备注**：自定义客户端 / 脚本连接时显式使用 RESP2 协议（Spring Data Redis 默认 RESP2，不受影响）；任务键带 TTL 24h。

### 2.3 PostgreSQL + pgvector

- **JDBC 连接串**
  ```
  jdbc:postgresql://192.168.0.50:5432/video_agent_vector?currentSchema=public
  ```
- **账号**：`postgres`　**密码**：`CHANGE_ME`
- **库名**：`video_agent_vector`　**schema**：`public`
- **向量表**：`kb_doc`；向量维度 `1024`；距离度量 COSINE；索引 HNSW。
- **psql 连接示例**
  ```
  psql -h 192.168.0.50 -p 5432 -U postgres -d video_agent_vector
  # 提示密码时输入 CHANGE_ME
  ```

### 2.4 Nacos

- **控制台地址**：`http://192.168.0.50:8848/nacos`
- **账号**：`nacos`　**密码**：`CHANGE_ME`
- **命名空间**：`public`
- **服务注册**：后端六个服务（gateway / workflow / content / llm / rag / asset）注册到此 Nacos。

### 2.5 Ollama（本地模型）

- **API 地址**：`http://192.168.0.50:11434`
- **鉴权**：内网免密，无需账号密码。
- **已拉模型**（以服务端 `ollama list` 为准）：对话 / 抽取类模型、`bge-m3:latest` 向量化模型（嵌入维度 1024）。
- **常用端点**
  ```
  POST http://192.168.0.50:11434/api/chat      # 对话 / 结构化抽取
  POST http://192.168.0.50:11434/api/embed     # 文本向量化
  GET  http://192.168.0.50:11434/api/tags      # 列出本地模型
  ```
- **备注**：模型名在配置里写无前缀名可被服务端正常解析；CPU 推理偏慢，Feign 与内部调用超时已对齐到 600s。

### 2.6 MongoDB

- **连接 URI**
  ```
  mongodb://videoagent:CHANGE_ME@192.168.0.50:27017/video_agent?authSource=admin
  ```
- **账号**：`videoagent`　**密码**：`CHANGE_ME`　**authSource**：`admin`
- **库名**：`video_agent`　**集合**：`drafts`（编排草稿）、`templates`。
- **备注**：草稿落库失败仅告警跳过，不阻断编排主链路；开关 `content.mongo.enabled` 可关闭草稿写入。

### 2.7 Milvus

- **gRPC 地址**：`192.168.0.50:19530`
- **健康检查**：`http://192.168.0.50:9091/healthz`（返回 200 OK）
- **账号**：`root`　**密码**：`CHANGE_ME`
- **集合**：`kb_doc`；维度 `1024`；度量 COSINE；索引 HNSW。
- **切换口径**：`rag.store.backend=pgvector`（默认）/ `milvus`；二者并存可迁移。
- **备注**：当前默认后端仍为 pgvector，Milvus 作为备选 / 规模化后端。

### 2.8 MinIO

- **S3 API**：`http://192.168.0.50:19000`
- **Web Console**：`http://192.168.0.50:19001`
- **账号**：`minioadmin`　**密码**：`CHANGE_ME`
- **用途**：Milvus 内部对象存储托管 bucket；业务后端一般不直连，素材对象存储为预留位。

### 2.9 RocketMQ

| 项 | 值 |
|---|---|
| NameServer | `192.168.0.50:9876` |
| Broker | `192.168.0.50:10911` |
| Topic | `videogenagent_task` |
| Producer Group | `videogenagent-producer` |
| Consumer Group | `videogenagent-consumer` |
| ACL accessKey | `videoagent` |
| ACL secretKey | `CHANGE_ME` |
| Dashboard | `http://192.168.0.50:8089`（无口令） |

- **ACL 说明**：Broker 10911 开启 ACL 校验，凭据经 `AclClientRPCHook` 注入 Producer / Consumer。
- **回退口径**：`videogenagent.mq.enabled=false` 即切回本地线程池兜底，不依赖 Broker 在线。
- **消息透传**：消息属性带 `taskId` / `traceId`，供跨链路排障。

## 三、端口一览（.50）

| 用途 | 端口 |
|---|---|
| MySQL / Redis / PostgreSQL / Nacos / Ollama | 3306 / 6379 / 5432 / 8848 / 11434 |
| RocketMQ NameServer / Broker / Dashboard | 9876 / 10911 / 8089 |
| MongoDB | 27017 |
| Milvus gRPC / 健康检查 | 19530 / 9091 |
| MinIO API / Console | 19000 / 19001 |

## 四、注意事项

1. **访问通道限制**：`.50` 的系统级远程通道（SSH / RDP / WinRM 等）未开放；当前仅限各服务应用层连接。新增系统级中间件需由在 `.50` 本机有管理员权限的人员安装。
2. **密码安全**：以上凭证为本地开发 / 演示环境使用；接入开放模型或上线前，API Key 走环境变量 / 配置中心注入，不写死 yml，日志与响应不回明文。
3. **刻意保留的命名**：数据库名 `video_agent` / `video_agent_vector`、Mongo / MQ 账号 `videoagent`、Milvus 集合名 `kb_doc` 属服务端已落地命名，更名会导致断连，请勿随意改动。
4. **配置对应位置**：各中间件连接参数见后端各模块 `src/main/resources/application.yml`；中间件台账与核查脚本见 `docs/ENV-INVENTORY.md`、`scripts/check_infra.py`。
