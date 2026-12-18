# 智影短视频编排平台（VideoGenAgent）

一句话梗概 → 剧集解构 → 角色三视图 → 分镜规划 → 关键帧 → 视频片段，全链路本地闭环探索。
后端 Spring Boot 3 微服务 + Nacos 注册配置，前端 Vue3 + Vue Flow 节点画布，SkyWalking 链路追踪。

## 一、技术栈

| 层 | 技术 |
|---|---|
| 后端 | Java 21、Spring Boot 3.3、Spring Cloud 2023、Spring Cloud Alibaba 2023.0.3 |
| 注册/配置 | Nacos 3.3.1（内网 192.168.0.50:8848） |
| 业务库 | MySQL 9.6（项目/剧本/角色/分镜元数据） |
| 向量库 | PostgreSQL 19 + pgvector（人设/语料 RAG 检索，1024 维 bge-m3） |
| 缓存/队列 | Redis 5.0（任务状态、缓存、分布式锁） |
| 模型 | 内网 Ollama：deepseek-local(1.8B，主链路) / deepseek-7b(复杂创意可选) / bge-m3(1024 维)；另留 Mock 离线兜底实现 |
| 链路追踪 | SkyWalking 9.7（agent + OAP + UI） |
| 前端 | Vue 3.5、Vite 5、@vue-flow/core、Axios |

## 二、模块与端口

| 模块 | 端口 | 职责 |
|---|---|---|
| videogenagent-gateway | 8080 | 统一入口、路由、负载均衡、跨域、traceId 回写 |
| videogenagent-workflow | 8101 | 流程编排、异步任务状态机，串联各服务 |
| videogenagent-content | 8102 | 剧本/角色/分镜 CRUD（MySQL） |
| videogenagent-llm | 8103 | Ollama 对话/结构化/向量化适配层 |
| videogenagent-rag | 8104 | pgvector 向量入库与相似度检索 |
| videogenagent-asset | 8105 | 本地素材存储、占位图生成、视频生成预留 |

## 三、架构

```
┌────────────── 前端 Vue3 + Vue Flow (:5173) ──────────────┐
└───────────────────────────┬────────────────────────────┘
                            │ /workflow /content /llm /rag /asset
┌───────────────────────────▼────────────────────────────┐
│ gateway :8080（Nacos 注册）                             │
├──────────────┬──────────────┬──────────────┬────────────┤
│ workflow:8101 │ content:8102  │ llm:8103     │ rag:8104    │
│ 编排/状态机   │ MySQL 元数据  │ Ollama 适配  │ pgvector    │
└──────────────┴──────────────┴──────────────┴────────────┘
                                   │
                          asset:8105 本地素材
                                   │
              SkyWalking agent → OAP:11800 → UI:8088
```

## 四、前置准备

### 1. 内网中间件（已部署于 192.168.0.50）

| 组件 | 地址 | 账号 |
|---|---|---|
| MySQL | 192.168.0.50:3306 | admin / CHANGE_ME |
| Redis | 192.168.0.50:6379 | 密码 CHANGE_ME |
| PostgreSQL | 192.168.0.50:5432 | postgres / CHANGE_ME |
| Nacos | 192.168.0.50:8848 | nacos / CHANGE_ME |

### 2. 初始化数据库

Python 统一连接层见 `scripts/db.py`（SQLAlchemy 2.x + PyMySQL + psycopg3，连接池/事务封装，账号按库区分，支持环境变量覆盖）。依赖：

```bash
pip install pymysql "psycopg[binary]" sqlalchemy cryptography
```

已内置初始化脚本（幂等可重复执行）：

```bash
python scripts/db.py            # 连接自检：MySQL / PG 版本 + 往返耗时 + 业务库列表
python scripts/init-db.py       # 建 MySQL 库表 + PG 向量库
python scripts/enable-pgvector.py  # 在向量库启用 pgvector 扩展
python scripts/check-pg.py      # 探测 vector 扩展可用性与 PG 版本
```

- MySQL：库 `video_agent`，表 `project / script / character_profile / storyboard`（脚本 `sql/schema-mysql.sql`；`character` 是 MySQL 保留字，故角色表命名为 `character_profile`）
- PostgreSQL：库 `video_agent_vector`，`kb_doc` 表由 rag 服务启动时自动创建（脚本 `sql/schema-postgres.sql`）
- 前置：PG 已安装 pgvector 扩展（`install.ps1 -WithPgVector`）

### 3. 模型服务（已接通内网 Ollama）

- 可达性：`http://192.168.0.50:11434/api/version`，模型 `deepseek-local` / `deepseek-7b` / `bge-m3`。
- 配置：`videogenagent-llm/src/main/resources/application.yml`，`llm.provider=ollama`；改回 `mock` 可离线兜底跑通链路。
- **模型分流（按这台服务器实测能力）**：
  - 主链路三段（解构 / 角色 / 分镜）固定 schema 抽取走 `deepseek-local`(1.8B，约 11～12 tok/s，30～60s/次)。
  - `deepseek-7b` 仅约 2.8 tok/s，主链路默认不调，留作复杂创意长文可选；read 超时已放到 300s 兜底。
  - 向量化走 `bge-m3`，固定 1024 维，与 pgvector 列定义一致。
- **已知局限**：1.8B 小模型结构化输出偶有字段嵌套/命名偏差，适配层已做容错（剥离 ```json 围栏、appearance 文本/平铺兼容、整数字段宽容转换）；解析失败自动回退内置占位结构，不阻断链路。追求稳定 JSON 质量时，可把主链路模型换成更强的 7B/外部模型，适配层接口不变。

### 4. 链路追踪（默认不挂 SkyWalking 探针）

本工程默认**不挂载** SkyWalking Java 探针（agent），链路标识走手写 traceId 贯通：
请求头 `X-Trace-Id` → MDC → Feign 透传 → 网关回写 → 日志 pattern。
SkyWalking OAP + UI 服务端在 `deploy/skywalking/docker-compose.yml` 预留，见 `deploy/skywalking/AGENT.md`。

## 五、启动步骤

### 后端

```bash
# 1. 打包（工程根目录）
mvn -DskipTests package

# 2. 启动全部服务（下游 → 上游，纯 java -jar，不挂探针）
.\scripts\start-services.ps1

# 停止
.\scripts\stop-services.ps1
```

### 前端

```bash
cd web
npm install
npm run dev      # http://127.0.0.1:5173
```

## 六、接口一览（经网关 :8080）

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | /workflow/run | Agent 编排路径，入参 `{synopsis}`，返回 `{taskId}`，异步跑完整流程 |
| POST | /workflow/run-pipeline | 固定流水线路径（与 Agent 编排对照） |
| GET | /workflow/task/{taskId} | 任务状态、用量（token/耗时/工具次数）、traceId、聚合结果、推理轨迹 |
| GET | /workflow/task/{taskId}/trajectory | 单独查询推理轨迹（Thought/Action/Observation/Reflection） |
| GET | /workflow/project/{projectId} | 项目聚合内容 |
| POST | /content/project | 创建项目 |
| GET | /content/{projectId} | 聚合查询 |
| POST | /llm/decompose | 剧集解构（响应带本次模型用量） |
| POST | /llm/characters | 角色设计 |
| POST | /llm/storyboard | 分镜规划 |
| POST | /rag/upsert | 知识入库（内部切分→向量化→落库） |
| POST | /rag/search | 相似度检索（元数据过滤 + 阈值 + TopK） |
| POST | /rag/context | 召回片段拼接为 grounding 上下文 |
| POST | /asset/image | 生成关键帧（占位图） |
| POST | /asset/video | 关键帧生成视频（占位） |

## 七、任务状态机

`QUEUED → DECOMPOSING → DESIGNING → STORYBOARDING → IMAGING → VIDEOING → DONE`，异常置 `FAILED`。
状态与结果存 Redis（`wf:task:{taskId}`），前端轮询 `/workflow/task/{taskId}`。

## 八、目录结构

```
videogenagent/
├── pom.xml                     # 父工程，统一依赖与版本
├── videogenagent-common/          # 统一返回/异常/TraceUtil/Feign 透传
├── videogenagent-gateway/         # 网关
├── videogenagent-workflow/        # 编排 + 异步任务 + agent 工具注册表/ReAct 循环/轨迹
├── videogenagent-content/         # 内容服务（MySQL）
├── videogenagent-llm/             # 模型服务（Prompt 模板 + 结构化输出 + 用量采集）
├── videogenagent-rag/             # 检索服务（切分入库 + 阈值检索 + grounding）
├── videogenagent-asset/           # 素材服务
├── web/                         # Vue3 前端
├── sql/                         # 数据库初始化脚本
├── docs/                        # Agent 岗位技能点 ↔ 代码对照文档
├── deploy/skywalking/           # OAP/UI compose + agent 接入说明
└── scripts/                     # db.py 统一连接层 + 初始化/自检/启停脚本
```

## 九、验证状态与本地排错

### 已验证

- Maven 多模块 `clean package` 编译打包通过，各模块 fat jar 产物正常。
- 六个服务均可正常启动并注册到 Nacos（日志 `Started ...Application`、`register finished`）。
- MySQL `video_agent` 库表、PG `video_agent_vector` 库与 pgvector 扩展、`kb_doc` 表初始化成功。
- 网关 → workflow → content/llm/rag/asset 的调用链路与 Feign 适配层代码打通。
- Ollama 适配层实测通过：解构 / 角色 / 分镜三段均返回真实模型结构化 JSON；`/llm/embed` 输出 3 条 × 1024 维向量。
- Python 统一连接层 `db.py` 自检通过（MySQL 9.6 / PG 19.0 连通，业务库列表正常），初始化脚本复用该连接层幂等执行成功。
- Agent 升级代码编译打包通过：工具注册表（Function Calling）、ReAct 编排循环、短期/长期记忆、推理轨迹与成本观测、RAG 切分/阈值检索/grounding 均已落地。
- llm 接口实测回传用量（prompt/completion/total token、模型名、耗时）；rag 实测入库 → 相似度检索（score 0.765）→ 上下文拼接链路正常，1024 维入库无报错。
- 前端推理轨迹面板落地：右侧时间线按 Thought/Action/Observation/Reflection 阶段色标渲染，顶部展示工具调用次数、累计 token、总耗时；每条轨迹展示工具名、入参键值、观察摘要与本次模型用量（输入/输出/token/耗时）。
- 端到端实测：提交任务后经解构 → 角色 → 分镜 → 占位出图/切片全流程跑到 `DONE`（9 次工具调用、2120 token、约 143s），角色 2 个正确入库并被聚合接口返回，轨迹 22 条完整回填到面板数据接口。
- 岗位技能点与代码位置对照见 `docs/AGENT-SKILLMAP.md`。

### 排错

| 现象 | 原因与处理 |
|---|---|
| Feign 报 `503 Load balancer does not contain an instance for the service xxx` | 服务刚启动，Nacos 注册/推送有延迟。稍等 10～20 秒重试，或重启对应服务；到 Nacos 控制台确认实例已注册、健康实例数 > 0。 |
| 启动后不久服务进程消失 | 后台进程随启动终端会话结束被回收。请用 `start-services.ps1` 启动并保持终端窗口；生产环境建议注册为系统服务（nssm）。 |
| 调用模型返回占位/Mock 文案 | 两种情况：① `llm.provider=mock` 离线模式，确认 Ollama 可达后改为 `ollama`；② 小模型本次输出解析为空，适配层回退占位，日志含 `解析为空，回退占位` 及原始输出片段，可据此调 prompt 或换更强模型。 |
| 模型调用 Read timed out | 两层超时都要对齐：① llm 服务内部调 Ollama 的 `timeout-seconds=300`；② workflow → llm 的 Feign 默认 read-timeout 仅 60s，1.8B 冷启动/负载波动接近上限就会断，已在 `workflow/application.yml` 配 `feign.client.config.default.read-timeout=300000`。7B 仅约 2.8 tok/s，长输出易超时；主链路默认走 1.8B，避免并发抢占（Ollama `OLLAMA_NUM_PARALLEL=1` 串行排队）。 |
| 端口被占用 | 先执行 `stop-services.ps1` 释放 8080/8101～8105。 |
| PG 报 `extension vector is not available` | pgvector 未安装，需在 PG 服务器执行 `install.ps1 -WithPgVector` 编译安装后再 `enable-pgvector.py`。 |
| content 保存/聚合角色接口报 500（SQL 1064） | 角色表曾用 MySQL 保留字 `character` 作表名，MP 生成 DML 未加反引号导致语法错误；已改为 `character_profile`。新建表名避开保留字即可，勿直接用 `order/character/role` 等作裸表名。 |

### 一键自检

```powershell
# 启动全部服务 → 提交任务 → 轮询至 DONE → 输出聚合结果（单会话内完成）
.\scripts\e2e-check.ps1
```

## 十、后续扩展

- **真实出图**：asset 服务 `generateImage` 对接 ComfyUI（SDXL/Flux）或图片 API，返回值约定不变。
- **真实视频**：`generateVideo` 接 FFmpeg 推拉缩放模拟，或外部视频模型（可灵/即梦/Wan）。
- **任务重试与幂等**：把节点拆为独立异步任务，失败重试、断点续跑。
- **角色一致性**：角色参考图入库 RAG，出图时作为参考图/IP-Adapter 输入。
- **配置中心化**：各服务配置迁入 Nacos 配置中心，按环境隔离命名空间。
