# 环境与工具清单（服务端 .50 / 本机代码机）

> 核查时间：2026-12-17。核查脚本：`scripts/check_infra.py`（只读，可重复运行）。
> 分工原则：**服务端中间件集中在 192.168.0.50；本机（192.168.0.103）只做代码、构建与调试，不在本机装数据库/缓存/模型服务。**

## 一、结论先行

当前闭环（梗概 → 解构 → 角色 → 分镜 → 关键帧 → 视频）所需的服务端组件在 `.50` 上**已全部就位**，本机开发工具也**齐全**，**没有必须立刻补装的硬性缺失**。

- 已在 `.50`：MySQL、Redis、PostgreSQL+pgvector、Nacos、Ollama、MongoDB、Milvus、RocketMQ。
- 已在本机：JDK 21、Maven、Node/npm、Python 驱动、Git、ffmpeg。
- 接通状态（2026-12-18）：**MongoDB、Milvus、RocketMQ 三套均已接通并实证**；RocketMQ 默认走 MQ 收发，本地线程池为可回退兜底。

## 二、服务端中间件（192.168.0.50）—— 已就绪

| 组件 | 端口 | 版本 / 状态 | 库 / 数据 | 账号 | 核查结论 |
|---|---|---|---|---|---|
| MySQL | 3306 | 9.6.0，连通 | 库 `video_agent`：`project` 43 行、`script` 34、`character_profile` 38、`storyboard` 92 | admin / CHANGE_ME | ✅ 四表齐全、有数据 |
| Redis | 6379 | ping OK | db0（0 key）、db1（87 key，任务/轨迹/记忆） | 密码 CHANGE_ME | ✅ 可用；客户端建议显式 RESP2（见第五节） |
| PostgreSQL | 5432 | 19.0，连通 | 库 `video_agent_vector`；`pgvector` 0.8.7；`kb_doc` 36 行 | postgres / CHANGE_ME | ✅ 扩展与向量表就绪 |
| Nacos | 8848 | actuator/health = UP | 服务注册发现（后端 6 个服务已注册） | nacos / CHANGE_ME | ✅ 注册中心可用 |
| Ollama | 11434 | HTTP 200 | 已拉：`qwen2.5:1.5b`、`qwen3:4b`、`bge-m3:latest`，另有 `qwen-rag`、`deepseek` 系列 | 内网免密 | ✅ 对话/嵌入模型就位；`bge-m3` 无前缀名可解析，嵌入维度 1024 |
| MongoDB | 27017 | 连通，STANDALONE | 库 `video_agent`；集合 `drafts`、`templates` | videoagent / CHANGE_ME（authSource=admin） | ✅ 草稿读写闭环已实证 |
| Milvus | 19530 / 9091 | gRPC 连通；healthz 200 OK | 集合 `kb_doc`（1024 维，HNSW + COSINE） | root / CHANGE_ME | ✅ 入库/检索闭环已实证；默认仍走 pgvector，可切换 |
| MinIO（Milvus 内部存储） | 19000 / 19001 | API / Console 正常 | bucket 由 Milvus 托管 | minioadmin / CHANGE_ME | ✅ 对象存储就位，后端一般不直连 |
| RocketMQ NameServer | 9876 | OPEN，无 ACL | topic `videogenagent_task` | — | ✅ 路由发现正常 |
| RocketMQ Broker | 10911 | OPEN，**开启 ACL** | 生产/消费组 `videogenagent-producer/consumer` | videoagent / CHANGE_ME | ✅ 投递/消费闭环已实证 |
| RocketMQ Dashboard | 8089 | 控制台正常 | — | 无口令 | ✅ 可查看 topic/消费组 |

### 端口连通性（.50）

| 用途 | 端口 | 状态 |
|---|---|---|
| MySQL / Redis / PG / Nacos / Ollama | 3306 / 6379 / 5432 / 8848 / 11434 | OPEN |
| RocketMQ NameServer / Broker / Dashboard | 9876 / 10911 / 8089 | OPEN |
| MongoDB | 27017 | OPEN |
| Milvus gRPC / 健康检查 / MinIO | 19530 / 9091 / 19000、19001 | OPEN |

### RocketMQ ACL 接入（2026-12-18 实证通过）

- CSV 标注"未开启 ACL"，实测 **Broker 10911 开启了 ACL 校验**；凭据 `videoagent / CHANGE_ME`，经 `AclClientRPCHook` 注入 Producer/Consumer。
- 实证：Producer `SEND_OK` 投递到 topic `videogenagent_task`，Consumer 消费线程拉取同 taskId 并交执行器；任务状态正常推进。
- 回退：`videogenagent.mq.enabled=false` 即切回本地线程池兜底，不依赖 Broker 在线。

## 三、本机开发 / 构建工具（192.168.0.103）—— 已就绪

| 工具 | 版本 | 用途 | 状态 |
|---|---|---|---|
| JDK | 21.0.11（`JAVA_HOME=C:\Program Files\Java\jdk-21`） | 后端编译运行 | ✅ |
| Maven | 3.9.16 | 后端构建 | ✅ |
| Node | v22.23.2（`D:\Program Files\nodejs`，用户 PATH 前置，未放系统盘） | 前端 dev/build | ✅ |
| npm | 10.9.8（prefix=`D:\Program Files\nodejs`，cache=`D:\Program Files\nodejs\cache`，镜像 npmmirror） | 前端依赖 | ✅ |
| Python | 3.13.16 | 数据库脚本/核查/数据处理 | ✅ |
| Git | 2.56.1 | 版本管理 | ✅ |
| ffmpeg | 8.1.2 | 素材本地推拉缩放模拟（asset 备用 provider） | ✅ |

本机 Python 已装驱动：`PyMySQL 1.2.4`、`redis 8.2.1`、`psycopg 3.3.10` / `psycopg2-binary 2.9.13`、`SQLAlchemy 2.1.10`、`cryptography 51.0.1`。

前端依赖（`web/package.json`）：`vue 3.5`、`axios 1.7`、`vite 5.4`、`@vitejs/plugin-vue 5.1`，`node_modules` 已安装，5173 可启动。

当前本机进程：网关 8080、workflow 8101、content 8102、llm 8103、rag 8104、asset 8105、前端 5173 均在监听。

## 四、预留扩展中间件（代码当前未用，按需再装，落点 .50）

> 这些对应 `docs/UPGRADE-PLAN.md` 的 P1/P2，**现阶段不装、不占资源**；确认要推进对应功能时再在 `.50` 部署。
> 安装脚本、配置片段与对接说明已就绪：`deploy/middleware/README.md`（Compose 编排 + 各组件 README）。

| 组件 | 默认端口 | 触发场景 | 当前状态 |
|---|---|---|---|
| RocketMQ | 9876 / 10911 | 长任务异步削峰、失败重投、结果回执（替代线程池+轮询） | ✅ 已接通，ACL `videoagent/CHANGE_ME`，投递/消费实证通过；`enabled=false` 可回退本地兜底 |
| MongoDB | 27017 | 草稿、非结构化产物存储；补多存储集成经验 | ✅ 已接通，`content.mongo.enabled=true`，草稿读写实证通过 |
| Milvus | 19530 | 向量库规模化；替代/并置 pgvector（岗 B/C 关键词） | ✅ 已接通，`rag.store.backend=milvus` 可切换；默认仍 pgvector |

### 本机 Python 可选包（代码侧，按需 `pip install`，不影响当前闭环）

| 包 | 用途 |
|---|---|
| fastapi / uvicorn | 若补 Python 侧 AI/RAG 对照服务（岗 B） |
| numpy / pandas | 语料清洗、数据集统计、评测集处理 |
| requests / httpx | 调第三方开放模型 / 素材 API |
| openai / dashscope | 接 OpenAI / 通义等开放 LLM 兼容端点 |

> 后端测试框架 `spring-boot-starter-test` 属于 Maven **代码依赖**，在本机 `pom.xml` 引入即可，不是服务端中间件。

## 五、安装通道与约束（重要）

- `.50` 的系统级远程通道 **22(SSH) / 3389(RDP) / 5985,5986(WinRM) / 9090 均未开放**，本机无法远程登录 `.50` 执行安装。
- 目前对 `.50` 的访问仅限各服务自身应用层连接（MySQL/Redis/PG/Nacos/Ollama）。
- **新增系统级中间件**（MQ/MongoDB/Milvus 等）：需由在 `.50` 本机有管理员权限的人安装；我可以交付对应的安装脚本、`application.yml` 配置与连接对接说明。
- 本机只装代码侧工具与依赖：JDK/Maven/Node/npm 已齐；Python 可选包、后端测试依赖在写对应功能时按需补。

## 六、小建议（非阻塞）

1. **Redis 客户端协议**：脚本/自定义客户端连接时显式 `protocol=2`，避免 RESP3 探测告警（`check_infra.py` 已处理；Spring Data Redis 默认 RESP2 不受影响）。
2. **模型名**：Ollama 标签带 `:latest` 后缀，配置里写无前缀名可被服务端正常解析；已实测 `bge-m3` 嵌入返回 1024 维，无需改动。
3. **配置外置**：后续接开放模型时，API Key 走环境变量/配置中心，不写进 yml（见 `UPGRADE-PLAN.md` P0-3）。
