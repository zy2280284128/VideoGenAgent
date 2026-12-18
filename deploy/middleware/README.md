# 预留中间件部署与对接总说明

> 部署目标：**192.168.0.50**（服务端）。本机（192.168.0.103）只负责代码、构建与调试，不在本机装数据库/队列/向量库。
> 这些组件对应 `docs/UPGRADE-PLAN.md` 的 P1/P2，**当前代码未依赖，按需启用**；不要一次性全起。
> 分工约束：.50 的 SSH/RDP/WinRM 未开放，本机无法远程安装；由你在 .50 本机执行本目录脚本与命令，我方提供配置、代码骨架与验证口径。

## 一、目录结构

```
deploy/middleware/
├── README.md                      # 本文件：总览、端口、顺序、对接索引
├── docker-compose.yml             # 三组分 profile 编排（mq / mongo / milvus）
├── rocketmq/
│   ├── README.md                  # RocketMQ 部署 + 后端对接（生产者/消费者骨架）
│   └── application.yml.snippet     # 后端配置片段
├── mongodb/
│   ├── README.md                  # MongoDB 部署 + 实体/Repository 骨架
│   ├── application.yml.snippet
│   └── init-mongo.js              # 集合与索引初始化
└── milvus/
    ├── README.md                  # Milvus 部署 + VectorStore 抽象/实现骨架
    └── application.yml.snippet
```

## 二、组件总览

| 优先级 | 组件 | 端口（.50） | 用途 | 对应岗位/方案 |
|---|---|---|---|---|
| P1 | RocketMQ | NameServer `9876`、Broker `10911`、Proxy `18080`、Dashboard `8089` | 长任务异步削峰、失败重投、回执 | 岗 C 消息队列/端到端集成；UPGRADE-PLAN P1-3 |
| P2 | MongoDB | `27017` | 草稿/中间产物/模板锚点等非结构化存储 | 岗 C 多存储集成；UPGRADE-PLAN P2-4 |
| P2 | Milvus | gRPC `19530`、Metrics `9091`、MinIO `19000/19001` | 向量库规模化，替代/并置 pgvector | 岗 B/C 向量库；UPGRADE-PLAN P1-5 |

> MQ 选型说明：工程基于 Spring Cloud Alibaba，RocketMQ 与其生态最顺，故默认选 RocketMQ。若团队更熟 Kafka，可改用 KRaft 模式单节点（9092），后端换 `spring-kafka` 依赖，对接思路一致。

## 三、前置条件（在 .50 本机确认）

1. 已安装 **Docker Desktop**（Windows 需 WSL2 或 Hyper-V 后端），`docker version` 能看到 Server 版本。
   - 若 .50 没有 Docker：各子 README 第四节给了原生安装备选（RocketMQ 二进制 / Mongo / Milvus 原生较重，建议 Milvus 仅在有 Docker 时启用）。
2. 内网互通：本机 → .50 各端口可访问（现有 MySQL/Redis/PG/Nacos/Ollama 已验证通）。
3. 端口未被占用：对照第二节端口表，避开已用的 3306/6379/5432/8848/11434。

## 四、安装顺序与命令

在 .50 本机进入本目录（`deploy/middleware`），按需要的组件启动：

```powershell
# 1) RocketMQ（先做这个，收益最直接）
docker compose --profile mq up -d

# 2) MongoDB（需要非结构化存储时再起）
docker compose --profile mongo up -d

# 3) Milvus（向量规模上来后再起；镜像大、占内存）
docker compose --profile milvus up -d

# 查看状态 / 跟踪日志
docker compose ps
docker logs -f mw-rocketmq-broker

# 停止（卷保留，数据不丢）
docker compose --profile mq down
```

## 五、后端对接索引（本机代码工程）

| 组件 | 依赖 | 配置 | 代码骨架 | 详情 |
|---|---|---|---|---|
| RocketMQ | `rocketmq-spring-boot-starter:2.3.3`（兼容 Boot 3） | `rocketmq/application.yml.snippet` | `TaskProducer` / `TaskConsumer` | `rocketmq/README.md` |
| MongoDB | `spring-boot-starter-data-mongodb` | `mongodb/application.yml.snippet` | `Draft` / `DraftRepository` | `mongodb/README.md` |
| Milvus | `milvus-sdk-java:2.4.10` | `milvus/application.yml.snippet` | `VectorStore` 接口 + `MilvusVectorStore` | `milvus/README.md` |

对接原则：
- **配置外置**：地址、账号、密钥走 `application.yml` 或环境变量，不写死在代码里。
- **开关灰度**：新链路用配置开关（如 `videogenagent.mq.enabled`、`rag.store`）切换，保留现有路径兜底。
- **边界清晰**：MySQL 存强结构业务数据；Mongo 存松散草稿；pgvector/Milvus 只存向量与切片元数据。

## 六、验证与复测

1. 组件起好后，在本机跑只读核查脚本：

   ```powershell
   cd D:\workplace\videogenagent\scripts
   python check_infra.py
   ```

   脚本会探测 9876/10911/27017/19530 等端口开放情况。
2. 各子 README “验证口径”一节：控制台可打开、后端无连接失败日志、收发/入库/检索走通。
3. 端到端：提交一条任务，观察任务状态在 Redis 中由 PENDING → RUNNING → SUCCESS/FAIL。

## 七、安全与持久化注意

- 内网演示环境默认口令仅用于联调；上线前改强口令，密钥走配置中心/环境变量。
- 数据持久化：compose 已命名卷（`mongo-data/etcd-data/minio-data`）；RocketMQ 消息落容器卷，重启策略 `unless-stopped`，生产建议挂载宿主机目录。
- 不要把管理端口（Dashboard/MinIO Console）暴露到公网。
- 换嵌入模型会改变向量维度，Milvus 集合需重建，不能直接复用旧数据。

## 八、回退

- 停组件：对应 `docker compose --profile <name> down`。
- 代码回退：移除新依赖/配置，开关切回现有路径即可，不影响已上线闭环。
