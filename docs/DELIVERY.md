# 智影短视频编排平台（VideoGenAgent）— 交付文档

> 一句话梗概 → 剧集解构 → 角色三视图 → 分镜规划 → 关键帧 → 视频片段，Agent 全链路自动编排并落地为可交付短片。
> 工程根目录：`D:\workplace\videogenagent`；本机（192.168.0.103）只保留代码与构建工具，服务端中间件集中部署在 192.168.0.50。

## 一、项目概述

| 项 | 内容 |
| --- | --- |
| 中文名称 | 智影短视频编排平台 |
| 英文标识 | VideoGenAgent |
| 定位 | 面向短视频 / 动画 / 品牌内容生产的 AI 智能编排平台，用 Agent 串联剧本、角色、分镜、素材与成片环节 |
| 后端形态 | Java 21 多模块微服务（Spring Boot 3.3 + Spring Cloud Alibaba） |
| 前端形态 | Vue 3 + Vite 单页应用，创作台 + 运营看板双视图 |
| 模型接入 | 内网 Ollama 本地模型（结构化抽取）+ bge-m3 向量化；预留 OpenAI 兼容接口与离线 Mock 兜底 |
| 数据存储 | MySQL 结构化元数据、PostgreSQL/pgvector（Milvus 备选）向量库、Redis 状态/缓存/轨迹、MongoDB 草稿、MinIO 对象存储（预留） |

## 二、技术栈

| 层 | 技术 |
| --- | --- |
| 后端语言 / 框架 | Java 21、Spring Boot 3.3.5、Spring Cloud 2023.0.3、Spring Cloud Alibaba 2023.0.3.2 |
| 注册 / 配置 | Nacos 3.3.1（服务注册发现） |
| 服务间调用 | OpenFeign + Spring Cloud LoadBalancer |
| 持久层 | MyBatis-Plus 3.5.7、MySQL 8.x 驱动、PostgreSQL 驱动 |
| 缓存 / 队列 | Redis（任务状态、轨迹、会话记忆、分布式锁）；RocketMQ 4.9.8（异步任务、回执、重试、死信） |
| 向量检索 | pgvector（1024 维 bge-m3）；Milvus 备选后端；混合检索 + 轻量重排 |
| 文档 / 工具 | Knife4j OpenAPI3、Hutool、Lombok |
| 前端 | Vue 3.5、Vite 5、Axios、@vue-flow/core |
| 对照服务 | Python FastAPI + Chroma/FAISS + Pandas 清洗（独立进程，不接入 Java 主链路） |
| 链路观测 | 手写 traceId 贯通（请求头 → MDC → Feign 透传 → 网关回写 → 日志）；SkyWalking OAP + UI 服务端预留，**不挂载 Java 探针** |

## 三、微服务划分与端口

| 模块 | 端口 | 职责 |
| --- | --- | --- |
| `videogenagent-gateway` | 8080 | 统一入口、路由、负载均衡、跨域、traceId 回写 |
| `videogenagent-workflow` | 8101 | Agent 编排、异步任务状态机、工具注册表、ReAct 循环、轨迹、评测、统计、定时报表 |
| `videogenagent-content` | 8102 | 项目 / 角色 / 分镜 CRUD（MySQL）、Mongo 草稿存取 |
| `videogenagent-llm` | 8103 | 对话 / 结构化输出 / 向量化适配层、模型用量采集、多模型灰度候选 |
| `videogenagent-rag` | 8104 | 语料切分入库、混合检索、重排、grounding 上下文拼接 |
| `videogenagent-asset` | 8105 | 图片 / 视频素材生成与占位降级，图片 / 视频分别选 Provider |
| 前端 Dev | 5173 | Vite 开发服务，代理 `/workflow /content /llm /rag /asset/` → 8080 |

### workflow 内部子包

`agent`（工具注册表 / ReAct 循环 / 反思）、`client`（Feign 下游客户端）、`config`（线程池 / 报表 / 反应式配置）、`controller`（编排 / 统计 / 评测 / 报表接口）、`dispatch`（本地线程池 / MQ 双派发网关）、`eval`（评测用例 / 报告 / 评测服务）、`mq`（生产者 / 消费者 / 死信）、`schedule`（定时报表与阈值预警）、`service`（编排业务服务）、`session`（多轮会话记忆）、`task`（任务状态与聚合）。

## 四、功能模块清单

### 4.1 Agent 编排链路（创作台）
- 一句话梗概输入，结构化填写集数与每集时长；后端强制校准集数与镜头时长，避免模型自由发挥。
- ReAct 编排：创意输入 → 剧集大纲 → 角色设定 → 分镜拆解 → 关键帧 → 视频片段六环节流转。
- 手写 Function Calling 工具体系：`ToolSpec`（工具定义）、`ToolExecutor`（执行回调）、`ToolResult`（产物 / 备注 / 耗时 / 用量）、`ToolRegistry`（注册 / 查找 / 清单汇总）、`AgentToolsConfig`（下游能力封装注册）。
- 反思校验：校验产物非空与必填字段，不合格记录反思并按策略重试。
- 记忆分层：短期记忆（会话内产物累积）+ 长期记忆（RAG 跨任务召回）。

### 4.2 编排画布看板
- 剧集解构、角色三视图、分镜台词三栏并排展示；分集卡片带集序标签，长分镜栏内部独立滚动，不撑高整行。
- 点击节点联动查看详情；历史任务回填画布与推理轨迹。

### 4.3 RAG 检索增强
- 入库：文本按固定长度 + 重叠窗口切分，逐片段向量化写入向量库。
- 检索：元数据（bizType）过滤 + 相似度阈值过滤 + TopK 排序 + 轻量重排。
- Grounding：召回片段拼接为上下文，注入编剧 Prompt，降低角色 / 风格漂移与幻觉。
- 检索繁忙 / 超时降级为空上下文，不阻断主链路。

### 4.4 多模型适配与灰度
- Provider 抽象可插拔：`ollama` / `openai` 兼容 / `mock` 离线兜底。
- 候选模型位（candidates）支持灰度对比；`ModelUsageRecorder` 按模型分组统计调用次数、成功率、Token、平均耗时。

### 4.5 自动化评测体系
- 内置评测用例集（离线回归基准），回放计算产物三模块完整度、工具成功率、关键词命中率、耗时与 Token。
- 评测报告接口汇总指标 + 逐条样本明细。

### 4.6 异步任务与存储
- RocketMQ 承载异步任务：回执、重试、死信；开关关闭时回退本地线程池直执。
- MongoDB 保存编排草稿与 AI 原始非结构化产物；草稿落库失败告警跳过，不影响主流程。
- Redis 维护任务状态、轨迹、会话记忆与分布式锁。

### 4.7 运营管理看板（后台视图）
- 汇总卡片：任务总数、成功率、平均耗时、总 Token、工具调用。
- 模型用量对比表、评测概览指标条、评测样本明细表、最新阈值预警、阈值配置网格、定时日报历史表。
- 数据并行拉取；接口失败保留空态，不阻断页面；Webhook 仅回是否已配置，不回明文。

### 4.8 推理轨迹与成本观测
- 轨迹面板按 Thought / Action / Observation / Reflection 阶段色标渲染时间线。
- 顶部汇总工具调用次数、累计 Token、总耗时；每条展示工具名、入参、观察摘要与本次模型用量。

## 五、关键接口（经网关 8080）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/workflow/run` | 提交编排任务，入参 `{synopsis, episodeCount, episodeDuration}`，返回 taskId，异步跑完整流程 |
| GET | `/workflow/task/{taskId}` | 任务状态、用量、traceId、聚合结果、推理轨迹 |
| GET | `/workflow/task/{taskId}/trajectory` | 单独查询推理轨迹 |
| GET | `/workflow/project/{projectId}` | 项目聚合内容 |
| GET | `/content/projects` | 作品库全部项目列表 |
| GET | `/workflow/stats` | 任务汇总：总数 / 状态分布 / 成功率 / 平均耗时 / Token / 工具调用 |
| GET | `/llm/model/usage` | 按模型分组的调用 / 成功率 / Token / 平均耗时 |
| GET | `/workflow/eval/report` | 评测概览 + 样本明细 |
| GET | `/workflow/eval/cases` | 评测基准用例清单 |
| GET | `/workflow/report/daily` | 定时日报列表（按日期倒序） |
| GET | `/workflow/report/alert` | 最新阈值越界告警（无越界返回 null） |
| GET | `/workflow/report/thresholds` | 报表开关与阈值配置（Webhook 不回明文） |
| POST | `/rag/upsert`、`/rag/search`、`/rag/context` | 入库 / 检索 / 上下文拼接 |

## 六、配置开关台账（均可回退）

| 开关 / 配置 | 默认 | 作用 | 回退口径 |
| --- | --- | --- | --- |
| `agent.react.mode` | `plan` | `plan` 计划驱动；`react` 模型自主选工具循环 | 切回 `plan` 稳定回退 |
| `agent.react.max-steps` | 12 | ReAct 最大步数 | 调小防死循环 |
| `videogenagent.mq.enabled` | `true` | RocketMQ 异步解耦 | 关闭走本地线程池直执 |
| `asset.image-provider` | `placeholder` | 占位图 / 远程文生图 | 未配置 base-url 自动降级占位 |
| `asset.video-provider` | `mock` | 关键帧占位 / 远程视频（异步提交 + 轮询） | 失败 / 超时降级关键帧 |
| `content.mongo.enabled` | `true` | MongoDB 草稿落库 | 关闭跳过草稿，不阻断主链路 |
| `llm.provider` | `ollama` | `ollama` / `mock` / `openai` | 切 `mock` 离线兜底 |
| `report.enabled` | — | 定时报表与阈值预警 | 关闭停止定时聚合 |

## 七、部署与启停

### 1. 打包（打包前先停后端，避免 jar 被进程锁）

```powershell
# 停后端（按端口杀进程）
.\scripts\stop-services.ps1

# 编译打包
mvn -DskipTests install
```

### 2. 启动（下游 → 上游，每服务间隔 5s；日志落 `storage/logs/*.out.log|*.err.log`）

```powershell
.\scripts\start-services.ps1
# 启动后等待约 35s 再做健康检查
```

### 3. 前端构建 / Dev

```powershell
cd web
# Node.js 位于 D:\Program Files\nodejs（v22.23.2），需前置进 PATH
$env:PATH = "D:\Program Files\nodejs;$env:PATH"
npm run build    # 生产构建
npm run dev      # 开发预览，5173
```

### 4. 健康检查

```powershell
foreach ($p in 8080,8101,8102,8103,8104,8105) {
  Invoke-RestMethod "http://127.0.0.1:$p/actuator/health"
}
```

## 八、验收 / 回归状态（本次交付）

- `mvn clean install`：7 模块 **BUILD SUCCESS**。
- 六服务 `/actuator/health` 全 **UP**；`/workflow/stats`、`/content/projects`、`/workflow/eval/report`、`/workflow/report/thresholds` 全 **OK**。
- 前端 `vite build` 通过；dev 200；创作台与运营看板双视图贯通，看板汇总卡片、模型用量、评测样本、阈值配置正常出数。
- 全工程旧坐标 / 包名 / 路径扫描残留 0；数据库名、外部凭证、前端路由路径按约定保留。

## 九、降级与容错约定

- **模型不可达**：LLM 调用异常返回空内容，下游走占位结构兜底，不阻断编排主链路；失败计入模型用量统计。
- **RAG 繁忙 / 超时**：检索降级为空上下文，梗概仍可进入编剧流程。
- **素材远程失败**：图片回退占位图，视频回退关键帧图；未配置远程端点即走占位。
- **草稿落库失败**：记录警告并跳过，不影响主流程产物。
- **参数校验失败**：统一返回结构化 400（首条字段错误）；未捕获异常只返回通用文案，详情带 traceId 记日志，内部异常文案与堆栈不外泄。

## 十、预留扩展

- 真实出图 / 视频：`draw_image` / `clip_video` 适配层预留，接 ComfyUI（SDXL/Flux）或外部视频模型即可替换占位实现。
- 多智能体协作：在 Supervisor 模式下拆分编剧 / 分镜 / 美术等专职 Agent，经消息总线协作。
- MCP / A2A 协议：工具层已抽象，可对接 Model Context Protocol 或 Agent-to-Agent 标准。
- 评测流水线：基于轨迹沉淀工具链成功率、任务完成度、产物合格率，接入自动化回归与模型 / 提示词版本对比。
- 配置中心化：各服务配置迁入 Nacos 配置中心，按环境隔离命名空间。

## 十一、目录结构

```
videogenagent/
├── pom.xml                          # 父工程，统一依赖与版本
├── videogenagent-common/            # 统一返回 / 异常 / traceId / Feign 透传 / 校验基线
├── videogenagent-gateway/            # 网关：路由、负载均衡、跨域、traceId 回写
├── videogenagent-workflow/           # 编排 + 异步任务 + Agent 工具注册表 / ReAct / 轨迹 / 评测 / 报表
├── videogenagent-content/            # 内容服务（MySQL + Mongo 草稿）
├── videogenagent-llm/               # 模型服务：Prompt 模板 + 结构化输出 + 用量采集 + 多模型候选
├── videogenagent-rag/                # 检索服务：切分入库 + 混合检索 + 重排 + grounding
├── videogenagent-asset/              # 素材服务：图片 / 视频 Provider 抽象与占位降级
├── web/                              # Vue3 前端（创作台 + 运营看板）
├── python/rag-service/               # FastAPI 对照服务（独立进程）
├── sql/                              # MySQL / PG 初始化脚本
├── deploy/skywalking/                # OAP / UI compose 与探针接入说明（预留）
├── scripts/                          # 统一连接层、初始化 / 自检 / 启停脚本
└── docs/                             # 交付文档、评审、SOP、技能点对照、面试笔记
```
