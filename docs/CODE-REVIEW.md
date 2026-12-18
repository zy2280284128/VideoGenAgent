# 智影短视频编排平台（VideoGenAgent）— Code Review 报告

> 工程根：`D:\workplace\videogenagent` ｜ 后端：Spring Cloud（Java 21 / Boot 3.3.5 / Cloud 2023.0.3）｜ 前端：Vue3 + Vite
> 审查方式：全量静态审查源码 / 配置 / SQL / 脚本 / 文档，后端打包 + 前端构建 + 端到端跑通验证。

---

## 一、本轮已直接修复并验证的问题

| # | 问题 | 位置 | 修复方式 | 验证 |
|---|------|------|----------|------|
| 1 | 阶段面板外层 `v-if="shots.length"` 内又放了 `v-if="!shots.length"` 的空态块，永不触发（死代码） | `web/src/App.vue` | 删除冗余空态块 | 前端 build 通过 |
| 2 | 轮询未做 try-catch，接口失败定时器空转并抛未捕获异常 | `web/src/App.vue` `poll()` | 失败时 `clearInterval` + toast 提示 | 前端 build 通过 |
| 3 | 任务 / 轨迹 Redis 键无 TTL，永久驻留 | `TaskService`、`TrajectoryStore` | 统一加 24h `Duration` 过期 | 后端 BUILD SUCCESS |
| 4 | 启停脚本用独立进程起 java 服务，控制台输出未落盘，排查 500 拿不到堆栈 | `scripts/start-services.ps1` | 新增 `storage/logs`，stdout/stderr 分别重定向 `.out.log` / `.err.log` | 实跑日志已落盘 |
| 5 | `@vue-flow/core` 被引入但源码零引用 | `web/package.json` | 从 dependencies 移除 | 前端 build 通过 |
| 6 | 占位图绘制的 `Graphics2D` 未释放 | `AssetService.generateImage` | 输出后 `g.dispose()` | 后端 BUILD SUCCESS |
| 7 | **Feign 读超时未生效**：yml 配了 `read-timeout: 600000`，但实际落到 Feign 默认 60s，分镜调用 `Read timed out` 导致任务 FAILED | 新增 `workflow/config/FeignConfig.java` | 显式注入 `Request.Options`（connect 5s / read 600s），覆盖默认 60s | 端到端 DONE |

**端到端验证结果**：提交一句话梗概 → 剧集解构 → 角色设计 → 分镜 → 占位关键帧 / 视频占位，状态机推进到 `DONE`，产物（剧集 / 角色 / 分镜）落库并经聚合接口返回，前后端字段贯通。

---

## 二、已实现功能（对照技能点）

### 2.1 编排与 Agent 体系（workflow）
- **Plan-and-Execute 编排**：固定流水线 `PipelineRunner` 与 Agent 编排 `AgentRunner` 两条路径对照。
- **手写 Function Calling 工具体系**：工具注册表 + 已注册工具（`create_project` / `save_script` / `save_characters` / `save_storyboards` / `remember` / `recall` / `draw_image` / `clip_video` / `llm_decompose` / `llm_characters` / `llm_storyboard`）。
- **双模式编排**：`agent.react.mode=plan`（默认，计划驱动固定阶段）/ `react`（纯 ReAct 自主循环）；`AgentDecisionService` 把工具清单 + 会话历史 + 观察交给模型，自主选工具与入参，决策 JSON 容错解析，未知工具 / 连续失败兜底退出。
- **ReAct 轨迹**：THOUGHT / ACTION / OBSERVATION / REFLECTION 四类条目，含工具名、入参、观察、备注、用量、耗时。
- **短期 / 长期记忆分层**：会话短期记忆由 `SessionMemoryService` 按 sessionId 持久化 Redis 列表（TTL 7 天、裁剪 50 轮）；长期记忆由 `remember` 写入 RAG、`recall` 相似度召回。
- **异步任务状态机**：`QUEUED → DECOMPOSING → DESIGNING → STORYBOARDING → IMAGING → VIDEOING → DONE / FAILED`，线程池 / RocketMQ 双后端隔离。
- **Feign 服务间集成**：llm / content / rag / asset 四个 client，经 Nacos 服务发现 + LoadBalancer；`/llm/chat` 通用对话端点供决策与多轮上下文调用。
- **轨迹与成本观测**：token 用量、耗时随任务返回，前端轨迹面板时间线 + 用量概览 + 阶段色标；`/workflow/stats` 跨任务聚合成功率 / 耗时 / token / 工具调用。
- **定时报表与预警**：`ReportScheduler` 按 cron 聚合日报落 Redis，成功率 / 失败数 / 平均耗时 / token 越界告警，Webhook 预留。

### 2.2 模型适配与结构化输出（llm）
- **Prompt 模板化**：系统提示词与变量分离，支持 few-shot 挂载。
- **结构化输出容错解析**：代码围栏剥离、数组根 / 对象根兼容、容器键别名（storyboards/shots/beats/list/items/frames）、尾逗号清理、括号配平抽取、单镜失败跳过、默认值补齐。
- **Reflection 校验重试**：必填字段校验，不合格回退占位并记录反思原因；工具层带重试。
- **用量统计**：prompt / 输出 token、耗时随响应回传。
- **降级兜底**：模型连接失败 / 超时 / 解析异常时返回空内容走占位，不阻断编排链路。
- **多模型适配**：`LlmProvider` 条件装配 ollama / mock / openai；openai 走 Chat Completions + Embeddings 兼容协议，可对接通义/DeepSeek/文心/Kimi/豆包，密钥经环境变量注入。

### 2.3 检索增强（rag）
- 重叠窗口切分、元数据挂载、相似度阈值 + TopK 过滤、grounding 上下文拼接、pgvector HNSW 检索、表结构幂等初始化、embed 异常降级。
- `VectorStore` 抽象：pgvector / Milvus 双实现条件装配；检索为关键词命中分 + 向量分加权融合，扩大候选池后重排截断 TopK，权重与候选倍数在 `rag.search` 可调。
- **Grounding 闭环**：workflow 编排前召回 TopK 片段，拼成参考资料注入解构 / 角色 / 分镜 Prompt；角色入库后分镜可召回角色人设资料，检索结果真正参与生成。

### 2.4 持久化与资产（content / asset）
- MySQL 四表：`project` / `script` / `character_profile`（避开保留字 character）/ `storyboard`；MyBatis-Plus 实体 + 聚合 DTO。
- 分镜字段全链路贯通：台词 dialogue / 音效 sound / 景别 shotType / 时长 duration / 场景 scene / 角色 role。
- **素材 Provider 抽象**：`AssetProvider` 接口 + `PlaceholderAssetProvider`（本地占位 PNG）/ `RemoteImageAssetProvider`（远程文生图，OpenAI 兼容 `/images/generations`）/ `RemoteVideoAssetProvider`（远程文生/图生视频，异步提交→轮询→取 URL）；图片按 `asset.image-provider`、视频按 `asset.video-provider` 分别选择，远程未配置 / 失败 / 超时自动降级占位；静态资源映射不变。

### 2.5 网关 / 公共件 / 可观测骨架（gateway / common）
- 网关路由 + CORS + traceId 响应头透传。
- 统一响应 `R`、全局异常、链路 trace 工具、Feign 透传。
- 链路追踪：手写 traceId 贯通（`X-Trace-Id` 请求头 → MDC → Feign 透传 → 网关回写 → 日志）；SkyWalking OAP/UI 服务端预留，默认不挂载探针。

---

## 三、未实现 / 占位 / 预留扩展

### 3.1 占位与未真正接入
| 项 | 现状 | 说明 |
|----|------|------|
| 真实文生图 | Provider 抽象就位，默认占位 | `RemoteImageAssetProvider` 对接 OpenAI 兼容 `/images/generations`；未配 `asset.remote.base-url/api-key` 或调用失败时自动降级本地占位 PNG |
| 真实文生视频 | 远程 Provider 已落地，默认占位 | `RemoteVideoAssetProvider` 异步提交→轮询→取视频 URL，超时/失败降级关键帧；`asset.video-provider=mock|remote` 开关，厂商取值键按通用约定适配 |
| 分镜真实模型输出 | 部分走 mock 兜底 | 真实模型分镜 JSON 解析未完全命中时回退三镜 mock；容错代码已就位，待真实脏输出实测 |
| 模型自主选工具的纯 ReAct 循环 | 已落地双模式 | 默认 `plan` 固定阶段流程；切 `agent.react.mode=react` 后由 `AgentDecisionService` 自主选工具与入参，决策容错、上限退出 |
| 会话多轮历史 | 已持久化 | `SessionMemoryService` 按 sessionId 存 Redis 列表，历史注入 ReAct 决策；查询接口 `/workflow/session/{id}/messages` |

### 3.2 协议 / 架构预留（SKILLMAP 第五节列明）
- MCP 协议接入、A2A 多智能体协作。
- Supervisor 多智能体分工编排。
- ~~自动化评测体系（轨迹回放 / 评分 / 回归集）~~ ✅ P2-1 已落地：离线评测集 + 完整度/工具成功率/关键词命中率指标 + 报告接口；在线模型回放预留。

### 3.3 前端未闭环项
- **已闭环**：集数 / 每集时长走结构化输入框并贯通提交（前端 → workflow → llm 校准）；作品库为真实项目列表，点击卡片回填编排画布。
- 风格 / 分辨率等其余 pill 仍仅展示，未绑定状态与提交。
- 角色库 / 模板导航仍为锚点占位，无真实数据。
- 角色 `consistencyRef` 未落库、前端未展示。

### 3.4 RAG 闭环（已打通）
- 编排流程在解构 / 角色 / 分镜前分别按 `bizType` 召回 TopK 片段，拼成 grounding 上下文注入对应编剧 Prompt；角色入库后分镜阶段可召回角色人设资料。检索异常 / 无召回降级为空串，不阻断链路。

---

## 四、遗留问题与分级优化建议

### P1 — 建议优先处理
1. **真实模型分镜解析实测**：在 Ollama 真实脏 JSON 输出上跑通容错；必要时收紧 Prompt 输出约束、降低单次镜头数。
2. **轨迹追加非原子**：`TrajectoryStore.append` 为"读全量 → 追加 → 写全量"，O(n²) 且并发追加可能丢条目。建议改 Redis List（`LPUSH/RPUSH`）或加分布式锁。

### P2 — 健壮性 / 整洁度
4. **`LlmController.toBean/toList`**：JSONUtil 二次往返冗余；入参为 null 时有解析风险。建议直接类型转换 + null 校验。
5. **content 冗余 Redis 配置**：`ContentService` 未注入 RedisTemplate，yml 中的 Redis 段可移除（或补实际使用）。
6. **悬空逻辑删除配置**：`mybatis-plus.global-config.db-config.logic-delete-field: deleted`，实体并无 `deleted` 字段；要么补字段，要么删配置。
7. **knife4j 已引入未启用**：content / llm 依赖里有 knife4j，但无文档注解与分组配置。补 OpenAPI 配置或移除依赖。
8. **ChunkService 边界**：切分未显式防御 overlap 为负 / 大于窗口的非法输入。

### P3 — 生产化（demo 阶段可保留）
9. **Gateway CORS**：`allowCredentials=true` 搭配 `allowedOriginPatterns="*"`，生产应收紧为明确来源白名单。
10. **明文口令**：MySQL / Redis / PG / Nacos 密码明文写在 yml，内网 demo 可接受；生产应走配置中心加密或环境变量。
11. ~~**异常信息泄漏**：全局异常处理器把内部 `getMessage()` 直接返回前端~~ ✅ P2-6 已收口：参数异常聚合首个字段错误返回结构化 400；未捕获异常只返回通用文案「系统内部异常，请稍后重试」，详情带 traceId 记日志，内部 message 不外泄。
12. **资源 / 流处理**：AssetService 仅 catch `IOException`，建议覆盖运行时异常并统一关闭资源。

---

## 五、运行环境现状（2026-12-17）

| 组件 | 地址 | 状态 |
|------|------|------|
| MySQL | 192.168.0.50:3306 / `video_agent` | 通 |
| Redis | 192.168.0.50:6379（workflow db=1） | 通 |
| PostgreSQL | 192.168.0.50:5432 / `video_agent_vector` | 通 |
| Nacos | 192.168.0.50:8848 | 通 |
| Ollama | 192.168.0.50:11434 | **通**（`qwen2.5:1.5b` / `qwen3:4b` / `bge-m3` 等已拉取） |

- 服务端口：gateway 8080、workflow 8101、content 8102、llm 8103、rag 8104、asset 8105；前端 dev 5173（代理 `/workflow /content /llm /rag /asset/` → 8080）。
- 模型配置：chat=`qwen2.5:1.5b`，deep=`qwen3:4b`，embed=`bge-m3`，num-ctx=8192，max-tokens=3072，temperature=0.6，超时 600s。
- 链路追踪默认**不挂载 SkyWalking 探针（agent）**：traceId 走手写贯通；OAP + UI 在 `deploy/skywalking/docker-compose.yml` 预留，当前未向其自动上报调用链。

---

## 六、P2 生产化 / 体系化落地核验（2026-12-18）

> 回归口径：`mvn -DskipTests install` 全量打包 SUCCESS；`mvn test` 通过；六服务 `/actuator/health` 全 UP；前端 `vite build` 通过。

| P2 项 | 落地产物 | 核验接口 / 口径 |
| --- | --- | --- |
| P2-1 自动化评测 | `eval/eval-cases.json` 评测集；`eval/EvalCase` / `EvalReport` / `EvalService` | `GET /workflow/eval/report`（完整度/工具成功率/关键词命中率/耗时 token）、`GET /workflow/eval/cases` |
| P2-2 多模型灰度 | `LlmProperties.candidates` 候选位；`ModelUsageRecorder` 内存聚合 | `GET /llm/model/usage`（按模型分组次数/成功率/token/平均耗时） |
| P2-3 视频模型 | `RemoteVideoAssetProvider` 异步轮询；`AssetProperties` 视频远程段 | `asset.video-provider=mock|remote`；失败/超时降级关键帧 |
| P2-4 Mongo 草稿 | 编排三处落草稿 + 降级不阻断；项目草稿列表 | `POST /content/draft`、`GET /content/draft/project/{projectId}` |
| P2-5 FastAPI 对照 | `python/rag-service/`（FastAPI + Chroma/FAISS + Pandas 清洗 + 建库脚本） | 独立进程，README 含安装/启动/对照说明 |
| P2-6 规范基线 | common `Assert` / `ResultCode` 扩展 / 全局异常收口；`docs/OPERATIONS-SOP.md` | 参数异常结构化 400；内部异常通用文案不外泄 |

**遗留预留**：在线模型回放（评测集逐条调编排链路）、按权重灰度分流、cross-encoder 重排、Webhook 告警接入位，均已留接口位，待真实厂商与模型接入后补齐。

## 七、后台运营管理看板落地核验（2026-12-18）

> 回归口径：后端 `mvn -DskipTests install` 全量 SUCCESS，六服务 `/actuator/health` 全 UP；前端 `vite build` 通过（76 模块）；内置浏览器实测六类数据经网关贯通、空态正确。

### 7.1 后端新增报表查询接口（经网关 8080）

| 接口 | 数据来源 | 口径 |
| --- | --- | --- |
| `GET /workflow/report/daily` | Redis 日报键 `wf:report:daily:{date}`（TTL 30 天） | 按日期倒序；无定时聚合时为空数组 |
| `GET /workflow/report/alert` | Redis 最新告警键 `wf:alert:latest` | 无越界记录时返回 `null` |
| `GET /workflow/report/thresholds` | `ReportProperties` 阈值配置 | `alertWebhook` 仅回 `none`/`configured`，不回明文 |

- 新增 `workflow/schedule/ReportQueryService.java`：日报扫描倒序、最新告警读取、阈值配置回传；`WorkflowController` 注入并暴露上述三个 GET。
- 复用既有接口：`GET /workflow/stats`（任务汇总）、`GET /llm/model/usage`（模型用量）、`GET /workflow/eval/report`（评测概览 + 样本明细）。

### 7.2 前端落地

- `web/src/components/AdminDashboard.vue`（新建，自包含）：并行拉取六类数据；含 5 张汇总卡片、模型用量对比表、评测概览 4 指标条、评测样本明细表、最新预警卡片、阈值配置网格、日报历史表；加载态 / 空态齐备，样式 scoped 复用全局 CSS 变量。
- `web/src/App.vue`：顶部导航切换「创作台 / 运营看板」，`view` ref 驱动 `v-if` 分流；不引入 vue-router。
- `web/src/api/index.js`：补齐 `getStats / getModelUsage / getEvalReport / getDailyReports / getLatestAlert / getThresholds`。

### 7.3 实测结果（2026-12-18 冷启动）

- 汇总卡片：任务总数 56、成功率 70.0%、平均耗时 2.0min、总 Token 67,632、工具调用 550，均出数。
- 评测概览：产物合格率 48.2%、工具成功率 92.1%、关键词命中率 0.0%、任务成功率 62.5%；样本明细 56 条，表头与状态/完整度/命中/工具/耗时/Token/备注列完整。
- 模型用量表：冷启动内存聚合为空，正确展示空态；提交生成任务后在此对比。
- 最新预警：无越界，绿色空态；阈值网格 6 项（开关启用、成功率下限 70.0%、失败数上限 10、耗时上限 5.0min、Token 上限 100,000、Webhook 未配置）。
- 日报历史：无定时聚合，正确空态；定时任务聚合后按日倒序填充。
- 回归：切回创作台，hero / 创作流 6 节点 / 作品库列表均正常，无样式与数据回归。

### 7.4 遗留与后续

- 日报需等待 `ReportScheduler` 定时聚合（或手动触发一次生成任务）才会有示例数据；告警需触发阈值越界才会写入 `wf:alert:latest`。
- 后续可扩展：看板按时间范围筛选、模型用量趋势折线、预警 Webhook 跳转、评测样本在线回放入口。
