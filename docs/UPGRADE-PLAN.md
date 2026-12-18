# 项目审核与扩展升级方案（面向三类岗位）

> 审核对象：`D:\workplace\videogenagent`（一句话梗概 → 剧集解构 → 角色三视图 → 分镜 → 关键帧 → 视频片段的 Agent 编排闭环，Java 21 + Spring Cloud Alibaba + Vue3）。
> 目标：在现有可运行骨架上，给出**便于后期接入第三方接口 / AI 模型**的实用升级路线，并贴合三张岗位 JD 的侧重点。
> 配套文档：`CODE-REVIEW.md`（已实现/占位/遗留分级）、`AGENT-SKILLMAP.md`（技能点—代码对照）、`ROOT-CAUSE-CANVAS.md`（前端回填/联动修复记录）。

---

## 一、审核结论速览

| 维度 | 现状 | 结论 |
|---|---|---|
| 业务闭环 | 梗概 → 解构 → 角色 → 分镜 → 关键帧 → 视频，编排链路贯通，聚合回填与前端看板已验证 | ✅ 闭环可用 |
| Agent 编排 | 手写 Function Calling 工具注册表 + Plan-and-Execute/ReAct 轨迹 + 短期/长期记忆分层 | ✅ 原理完整，纯模型自主选工具未做 |
| RAG | 切片 → 向量化（bge-m3）→ 元数据/阈值/TopK 检索 → grounding 注入 Prompt | ✅ 主链路通，缺重排/混合检索/向量库抽象 |
| 模型接入 | `LlmProvider` 接口 + 条件装配（ollama/mock），配置化切换 | ✅ 抽象位已留好，仅缺开放 API 实现 |
| 可观测 | 轨迹落 Redis、token/耗时/工具次数统计、手写 traceId 贯通、降级兜底 | ⚠️ 有单次用量，缺跨任务成功率/成本/合格率看板与预警 |
| 工程质量 | 可编译可运行 | ❌ 无后端测试、无 actuator 健康/指标、无 MQ、无配置加密 |
| 第三方素材 | 出图/出视频为占位实现，返回值约定已预留 | ⚠️ 未抽象 Provider，接真实模型需改 Service |

**总体判断**：骨架与抽象方向是对的（Provider/工具/轨迹都留了扩展位），主要缺口集中在 **可观测与工程化（岗 A）、RAG 深度与多轮/多库（岗 B）、Agent 自主决策与消息队列/测试（岗 C）**。下面按岗位映射后分级落地。

---

## 二、三岗位 JD 画像 → 工程现状映射

### 岗 A：应用集成与运维迭代（自动化 / 监控 / 成本 / 选型）

**JD 侧重**：接口与脚本/RPA 流程对接、自动化看板、定时报表、异常预警、可复用组件；上线后监控接口成功率、模型调用成本、准确率并持续调优；技术预研与方案对比选型；配套 SOP 文档。

| 要求要点 | 已具备（代码位置） | 主要缺口 |
|---|---|---|
| 调用成本/耗时观测 | `TaskDTO.totalTokens/elapsedMs/toolCalls`、`TrajectoryEntry` 用量快照、`TrajectoryStore` | 只有单次任务，无跨任务聚合；无单价折算成本；无成功率/合格率口径 |
| 接口成功率/异常预警 | 链路降级兜底、`BizException`、日志落盘、手写 traceId | 无 actuator 健康端点、无指标暴露、无告警规则、无失败重试统计 |
| 自动化看板/报表 | 前端轨迹面板 `TrajectoryPanel.vue`（时间线+用量概览） | 无汇总看板（按日/按模型/按任务的成功率、耗时、token、成本）；无定时任务 |
| 可复用组件 | 工具注册表、`PromptTemplate`、Feign 客户端、common 公共件 | 缺统一调用封装（限流/重试/熔断/超时）与组件清单文档 |
| 技术选型对比 | Provider 可切换 ollama/mock | 无多模型灰度/A-B 对比记录位；无选型评估表 |

### 岗 B：AI 应用 / RAG 工程（RAG 全流程 / 向量库 / 接口 / 部署 / 数据处理）

**JD 侧重**：Python、大模型应用/AIGC 落地；Prompt 工程与上下文优化；精通 RAG 全流程（知识库搭建、切片、向量/重排优化）；Pandas/NumPy 数据处理；FastAPI/Flask 开发 AI 接口、模型部署调试；Milvus/FAISS/Chroma；知识库/长文本/多轮对话优化；企业微信接口优先。

| 要求要点 | 已具备（代码位置） | 主要缺口 |
|---|---|---|
| RAG 切片/向量化/检索 | `ChunkService`（定长+重叠）、`RagService.search`（bizType 过滤+阈值+TopK）、`buildContext` grounding | 切片策略单一；无 rerank 重排；无关键词+向量混合检索；无语义/段落切分 |
| 向量数据库 | pgvector 入库、HNSW 索引、余弦相似度 | 检索/入库与 pgvector SQL 耦合，未抽象 `VectorStore` 接口，换 Milvus/Chroma 成本高 |
| Prompt / 上下文优化 | `PromptTemplate` 系统/示例分层、变量占位、few-shot | 模板硬编码在 Service 内，未外置 Nacos/文件做版本与 A/B；上下文窗口未做截断/预算控制 |
| AI 接口 / 部署 | Feign + RestClient 调内网 Ollama，服务化部署 | 未引 actuator/健康检查；无模型可达性预热；无独立推理服务边界 |
| 多轮对话 / 长文本 | 单次梗概生成，`AgentContext.memory` 累积中间产物 | 无会话历史表与多轮上下文拼接；无长文档分章/摘要链路 |
| 数据处理 | 脚本 `scripts/*.py`（pymysql/redis 演示数据） | 无数据集/评测集管理；缺 Pandas/NumPy 侧的语料清洗与统计脚本 |

> **栈差异说明**：岗 B JD 偏 Python/FastAPI，本工程为 Java/Spring 栈。两条可选路线：① 以 Java 实现为主讲清 RAG 原理，面试对标 LangChain/FAISS 概念；② 补一个轻量 Python 推理/RAG 对照服务（FastAPI + Chroma/FAISS），覆盖 JD 关键词。建议先做 ①，确有 Python 岗位再补 ②。

### 岗 C：Agent / 智能体开发（LLM API / Function Call / 框架 / 集成 / 测试规范）

**JD 侧重**：LLM 原理与 API（OpenAI/文心/通义）、Prompt Engineering、Function Call；LangChain/LlamaIndex/AutoGPT；向量库与 RAG；MySQL/MongoDB、消息队列、第三方接口端到端对接；问题排查、代码规范与测试意识。

| 要求要点 | 已具备（代码位置） | 主要缺口 |
|---|---|---|
| Function Calling | `ToolSpec/ToolExecutor/ToolResult/ToolRegistry/AgentToolsConfig`，注册 10 个工具 | 工具参数 schema 未对齐 OpenAI function-call JSON Schema；未做模型侧 tools 下发 |
| ReAct / 编排 | `AgentRunner` Thought-Action-Observation-Reflection 循环、反思重试 | 工具由阶段计划选定，**模型不自主决策工具**（纯 ReAct 未落地） |
| LLM API 接入 | `LlmProvider` 接口 + 条件装配 | 仅 Ollama/Mock，缺 OpenAI 兼容/通义/文心/DeepSeek 实现；密钥走配置未加密 |
| 存储集成 | MySQL（业务）、Redis（任务/轨迹/记忆）、PostgreSQL（向量） | 无 MongoDB 示例；事务/一致性边界未文档化 |
| 消息队列 | 线程池 `@Async("workflowExecutor")` + Redis 轮询 | 无 MQ（Kafka/RocketMQ/Redis Stream），长任务解耦与削峰未做 |
| 端到端第三方对接 | Feign 服务间调用、`draw_image/clip_video` 工具位 | 对外第三方（出图/视频/IM）未真正接入；回调/异步回执机制缺失 |
| 测试与规范 | 可编译、降级兜底 | **后端无任何单测/集成测**；缺统一异常/日志/编码规范基线 |

---

## 三、第三方接口与 AI 模型扩展点设计

### 3.1 LLM 接入：在现有 `LlmProvider` 上新增实现（推荐，改动最小）

现状：`LlmProvider.chat(messages, deep)` / `embed(texts)`；`OllamaLlmProvider`、`MockLlmProvider` 用 `@ConditionalOnProperty(name="llm.provider", ...)` 切换；`LlmProperties` 承载模型与超时配置。

扩展方式：
1. 新增 `OpenAiCompatibleProvider`（`havingValue = "openai"`），实现 OpenAI Chat Completions / Embeddings 兼容协议，同一套 `Message`/`ChatResult` 转换；通义千问、DeepSeek、文心、Kimi 等多为 OpenAI 兼容端点，可复用同一实现，仅 `baseUrl / apiKey / model` 不同。
2. `LlmProperties` 增加 `openai { baseUrl, apiKey, chatModel, deepModel, embedModel, timeout }`；密钥从环境变量/配置中心注入，不写死 yml。
3. 保留 `deep` 双模型路由：轻量模型走对话，高质量模型走复杂分镜，便于成本/质量对比。

```
llm:
  provider: openai            # ollama | mock | openai
  openai:
    base-url: https://api.deepseek.com/v1
    api-key: ${LLM_API_KEY}
    chat-model: deepseek-chat
    deep-model: deepseek-reasoner
    embed-model: bge-m3
    timeout-seconds: 120
```

### 3.2 素材生成接入：把 `AssetService` 抽象成 Provider

现状：`AssetService.generateImage(prompt, refName)`、`generateVideo(imageUrl, prompt, duration)` 为占位实现，`AssetProperties.videoProvider` 预留。

扩展方式：
1. 抽 `AssetProvider { String generateImage(prompt, refName); String generateVideo(imageUrl, prompt, duration); }`，仿 LLM 做条件装配。
2. 内置 `PlaceholderAssetProvider`（现状占位）与 `RemoteImageProvider`（即梦/SD/ComfyUI/火山等文生图）、`RemoteVideoProvider`（文生视频/图生视频）。
3. 对外统一返回素材 URL/本地路径，工具层 `draw_image/clip_video` 不感知厂商；产物落 `storyboard.imageUrl/videoUrl` 约定不变。

### 3.3 向量库抽象：为换 Milvus/Chroma/FAISS 留接口

现状：`RagService` 内 SQL 与 pgvector 耦合。建议抽 `VectorStore { upsert(chunk, vector, meta); search(queryVec, topK, filter); }`，pgvector 为默认实现，后续可接 Milvus/Chroma/FAISS（对应岗 B/C 关键词）。检索层保留：元数据过滤 → 相似度阈值 → TopK → （新增）rerank 重排。

### 3.4 异步解耦：从线程池+轮询演进到 MQ

现状：`@Async` 线程池跑长任务，前端 1.5s 轮询 Redis 任务状态。扩展路径：
- 轻量演进：引入 Redis Stream 做任务队列与状态回写，削峰与重试可控；
- 生产演进：接 RocketMQ/Kafka，任务下发 → 消费执行 → 结果回执，支持失败重投与死信；
- 对应岗 C“消息队列、第三方端到端对接”。

### 3.5 外部业务系统对接位

- 企微/IM 推送（岗 B 优先项）：产物生成后经 webhook/API 推送到群聊，作为一个独立通知工具挂进注册表。
- BI/后台/内部库（岗 A）：把任务聚合结果、成本/成功率指标落到可复用的统计接口，供看板或定时报表拉取。

---

## 四、分优先级升级清单

> 工作量为粗估（人日），按“投入小、贴 JD、便于扩展”排序。

### P0 —— 先做：补齐岗位答辩最常被追问的硬缺口（建议 1 周内）

> 状态口径：✅ 本轮已落地并回归通过；🟡 部分落地、剩余待补；⬜ 尚未开始。

| # | 升级项 | 岗位侧重 | 改动点 | 收益 | 状态 |
|---|---|---|---|---|---|
| P0-1 | **补后端测试骨架** | 岗 C | 引 `spring-boot-starter-test`；对 JSON 容错解析、`RagService.search`、工具注册表、聚合 DTO 写单测；关键链路一个集成测 | 代码规范/测试意识落点；重构有回归保障 | 🟡 已引测试骨架并补 `ChunkServiceTest`（切分/空输入/短文本 3 例）；解析/检索/校准单测待扩 |
| P0-2 | **指标与成本看板接口** | 岗 A | 聚合 Redis 任务：成功率、平均耗时、token 总量、工具成功率、产物合格率；暴露 `/workflow/stats`；前端加汇总卡片 | 直接对应“成功率/成本/准确率监控” | 🟡 后端 `GET /workflow/stats` 已出（总数/状态分布/成功率/平均耗时/token/工具调用）；前端汇总卡片待补 |
| P0-3 | **OpenAI 兼容 Provider 落地** | 岗 C/B | 新增 `OpenAiCompatibleProvider` + 配置段；保持 `chat/embed` 接口不变；密钥环境变量注入 | 可一键切到通义/DeepSeek/文心，演示真实 API | ✅ 已落地：Chat Completions + Embeddings 兼容端点，`llm.provider=openai` 切换，`LLM_API_KEY` 环境变量注入 |
| P0-4 | **RAG 重排与混合检索补位** | 岗 B/C | 检索后加 rerank（可先规则/关键词打分，再接重排模型）；关键词倒排 + 向量融合；阈值/TopK 可配 | 对应“向量/重排优化”，检索质量可见提升 | ✅ 已落地：扩大候选池 → 关键词命中分 + 向量分加权融合 → 重排截断 TopK；权重/候选倍数可配；规则轻量重排，重排模型待接 |
| P0-5 | **Prompt 模板外置与上下文预算** | 岗 B/C | 模板移到 `resources/prompt/` 或 Nacos，支持版本；上下文拼接按 token 预算截断，防超窗 | 上下文优化、可灰度调优 | ⬜ 尚未开始 |
| P0-6 | **actuator 健康/指标 + 配置脱敏** | 岗 A/C | 引入 actuator，暴露 health/info/metrics；接口密钥脱敏；异常信息不外泄 | 部署运维基线，排查与上线合规 | ✅ 六服务 `health/info/metrics` 已暴露并回归 UP；密钥脱敏/异常文案收口仍待 P3 处理 |

### P1 —— 再做：扩展能力与真实第三方接入（2–4 周）

| # | 升级项 | 岗位侧重 | 改动点 | 收益 | 状态 |
|---|---|---|---|---|---|
| P1-1 | **纯 ReAct：模型自主选工具** | 岗 C | 工具清单下发模型，解析工具名+参数执行；`agent.react.mode=plan/react` 开关，默认 plan 稳定回退；决策 JSON 容错、未知工具/连续失败兜底 | 对应 LangChain AgentExecutor 能力，答辩亮点 | ✅ 已落地：`AgentDecisionService` 自主决策循环 + `AgentRunner` 双模式；强模型上可切 react |
| P1-2 | **AssetProvider 抽象 + 真实文生图** | 岗 B/C | 抽 `AssetProvider`；`PlaceholderAssetProvider` 占位 + `RemoteImageAssetProvider` 远程文生图（OpenAI 兼容 `/images/generations`）；失败/未配置自动降级占位 | 闭环从 mock 走向真实 AIGC，厂商可切换 | ✅ 已抽象双实现；真实厂商仅需配 `asset.remote.base-url/api-key/model` |
| P1-3 | **消息队列异步解耦** | 岗 C | RocketMQ 收发；并发线程可配、逐条容错、失败重投 `RECONSUME_LATER`、重试阈值死信告警并兜底标记 FAILED；消息属性透传 taskId/traceId | 削峰重试、端到端异步对接 | ✅ 已强化：死信阈值告警 + 失败状态兜底；回执随任务状态回写 Redis |
| P1-4 | **多轮对话与会话记忆** | 岗 B | Redis 会话列表持久化（TTL 7 天、裁剪最近 50 轮）；历史拼接注入 ReAct 决策；`GET /workflow/session/{id}/messages` 查询 | 对应“长文本/多轮对话优化” | ✅ 已落地：`SessionMemoryService` + 会话消息读写；长期记忆仍走 RAG |
| P1-5 | **VectorStore 抽象** | 岗 B/C | 抽接口，pgvector 默认实现，预留 Milvus/Chroma/FAISS 适配 | 换库不改业务，覆盖岗位关键词 | ✅ 上一轮已完成（pgvector / Milvus 双实现） |
| P1-6 | **定时报表 / 预警** | 岗 A | `@Scheduled` 日报聚合 stats 落 Redis；成功率/失败数/平均耗时/token 阈值越界告警；Webhook 预留（企微/钉钉/飞书） | 自动化报表与异常预警落地 | ✅ 已落地：`ReportScheduler`，阈值与 cron 可配，`report.enabled` 开关 |

### P2 —— 生产化与体系化（按需）

| # | 升级项 | 岗位侧重 | 说明 | 状态 |
|---|---|---|---|---|
| P2-1 | 自动化评测体系 | 岗 A/B/C | 建评测集，按轨迹回放计算产物合格率、检索命中率、工具成功率；回归对比模型/提示词版本 | ✅ 已落地：`eval/eval-cases.json` 评测集 + `EvalService`（三模块完整度/工具成功率/关键词命中率/耗时 token），`GET /workflow/eval/report`、`GET /workflow/eval/cases`；在线模型回放预留 |
| P2-2 | 多模型灰度/A-B | 岗 A | 同任务分流不同 Provider，对比成本/质量/延迟，沉淀选型评估表 | ✅ 已落地：`LlmProperties.candidates` 灰度候选位 + `ModelUsageRecorder` 按模型分组调用次数/成功率/token/平均耗时，`GET /llm/model/usage`；按权重分流与选型评估表预留 |
| P2-3 | 出视频模型接入 | 岗 B/C | `RemoteVideoProvider` 接文生视频/图生视频，异步回执轮询 | ✅ 已落地：`RemoteVideoAssetProvider` 异步提交→轮询→取 URL，超时/失败降级关键帧；`AssetProperties` 视频远程段可配，`asset.video-provider=mock|remote` 开关 |
| P2-4 | MongoDB 存储示例 | 岗 C | 草稿/非结构化产物落 Mongo，补多存储集成经验 | ✅ 已落地：编排链路三处（script/character/storyboard）落草稿并降级不阻断；`GET /content/draft/project/{projectId}` 倒序列表 |
| P2-5 | Python FastAPI 对照服务 | 岗 B | 若目标岗偏 Python：补 FastAPI + Chroma/FAISS + Pandas 清洗脚本的独立服务 | ✅ 已落地：`python/rag-service/`（FastAPI 入库/检索/清洗，Chroma/FAISS 切换，Pandas 清洗，离线建库脚本 + README），独立进程不接入 Java 主链路 |
| P2-6 | 工程规范基线 | 岗 C | 统一异常码、日志规范、参数校验、代码风格；SOP 与运维文档 | ✅ 已落地：common 补 `Assert` 校验工具、`ResultCode` 扩展、全局异常收口（参数异常结构化 400、内部异常通用文案不外泄）；`docs/OPERATIONS-SOP.md` 运维 SOP（启停/健康检查/开关台账/故障排查/日志规范） |
| P2-7 | 后台运营管理看板 | 岗 A | 评测报告、任务汇总卡片、多模型用量、定时报表/阈值预警在页面直观可视化，运营指标一屏掌握 | ✅ 已落地：后端 `ReportQueryService` + `GET /workflow/report/daily|alert|thresholds`（日报/告警/阈值回传，Webhook 不回明文）；前端 `AdminDashboard.vue` 并行拉取六类数据（汇总卡片/模型用量/评测概览/样本明细/预警/阈值/日报历史），顶部导航切换「创作台 / 运营看板」，无新增路由依赖；实测六接口贯通、空态正确 |

---

## 五、建议先落地的 P0 验证口径

```powershell
# 1. 编译 + 跑测试（P0-1 后应出现 test 目录）
mvn -DskipTests=false clean package

# 2. 启动依赖与服务
.\scripts\start-services.ps1

# 3. 指标看板接口（P0-2）
GET http://127.0.0.1:8080/workflow/stats

# 4. 切换开放模型（P0-3，先配好 LLM_API_KEY 环境变量）
#    llm.provider=openai 后提交任务，观察轨迹面板用量与真实输出

# 5. RAG 检索质量（P0-4）：入库后对比 topK 召回片段与重排顺序
POST http://127.0.0.1:8104/rag/search
```

---

## 六、面试/答辩口径（对照三张 JD 怎么讲）

- **岗 A（集成运维）**：“任务全链路有 traceId 贯通、轨迹与 token/耗时落盘；下一步把成功率、成本、合格率做成汇总指标接口和定时报表，阈值触发告警；接入第三方只走 Provider 与工具注册表，组件可复用。”
- **岗 B（RAG/AI 应用）**：“RAG 已跑通切片→向量化→元数据/阈值/TopK 检索→grounding 注入；当前 pgvector，已留 VectorStore 接口可换 Milvus/Chroma/FAISS；后续补重排、混合检索、多轮上下文与评测集。”
- **岗 C（Agent 开发）**：“手写了 Function Calling 工具注册表与 ReAct 循环，记忆分层、反思重试、轨迹可观测；Provider 抽象支持 OpenAI/通义/文心等多模型；下一步落地模型自主选工具、MQ 解耦与真实素材模型对接，并补单测/集成测。”

---

## 附：本次审核确认的现状事实（避免方案落空）

- 测试骨架已落地：`spring-boot-starter-test` 引入 rag 模块，`ChunkServiceTest` 为示范单测；除 rag 外模块的解析/检索/校准单测仍待扩。
- actuator 已接入：六服务暴露 `/actuator/health`、`/info`、`/metrics`，健康检查回归 UP。
- 模型适配：`LlmProvider` 现有 ollama / mock / openai 三种实现；`openai` 走 Chat Completions + Embeddings 兼容协议，密钥经 `LLM_API_KEY` 环境变量注入，`llm.provider=openai` 切换。
- 任务观测：`GET /workflow/stats` 聚合任务总数/状态分布/成功率/平均耗时/token/工具调用，供成功率与成本看板。
- RAG：`VectorStore` 已抽象（pgvector / Milvus 双实现）；检索为关键词命中分 + 向量分加权融合后重排截断 TopK；权重、候选倍数在 `rag.search` 可调。
- 素材：已抽 `AssetProvider` 接口，`placeholder`（本地占位图）/ `remote`（远程文生图，OpenAI 兼容 `/images/generations`）双实现，`asset.image-provider` 切换，远程失败自动降级占位；视频模型对接预留。
- Agent 编排：`agent.react.mode=plan`（默认，计划驱动固定阶段）/ `react`（模型自主选工具循环）；`AgentDecisionService` 把工具清单 + 会话历史 + 观察交给模型决策，决策 JSON 容错解析。
- 会话记忆：`SessionMemoryService` 按 sessionId 把多轮消息存 Redis 列表（TTL 7 天、裁剪 50 轮），`/workflow/session/{id}/messages` 可查；长期记忆仍走 RAG 召回。
- MQ 强化：RocketMQ 消费者并发线程可配、逐条容错、失败重投，重试达 `maxReconsumeTimes` 记死信告警并兜底标记 FAILED；消息带 taskId/traceId 属性。
- 报表预警：`ReportScheduler` 按 `report.daily-cron` 聚合日报落 Redis，成功率/失败数/平均耗时/token 越界告警；`report.alert-webhook` 非空时推送文本机器人。
- 已知遗留分级见 `CODE-REVIEW.md` 第三、四节（P1 分镜脏 JSON 实测、TrajectoryStore 非原子；P2 冗余配置/边界防御；P3 CORS/加密/脱敏/资源关闭）。
