# 运维 SOP（标准作业规程）

> 适用范围：VideoGenAgent（智影短视频编排平台）一句话梗概 → 剧集解构 → 角色三视图 → 分镜 → 关键帧 → 视频片段 编排闭环。
> 分工口径：**本机（192.168.0.103）只保留代码与构建工具**；服务端中间件集中部署在 **192.168.0.50**。

## 一、服务清单与端口

| 服务 | 模块 | 端口 | 说明 |
| --- | --- | --- | --- |
| Gateway | videogenagent-gateway | 8080 | 统一网关，前端与外部调用入口 |
| Workflow | videogenagent-workflow | 8101 | Agent 编排、任务状态、轨迹、评测、统计 |
| Content | videogenagent-content | 8102 | 项目/角色/分镜落库、Mongo 草稿 |
| LLM | videogenagent-llm | 8103 | 对话/结构化输出/向量化适配层、模型用量对比 |
| RAG | videogenagent-rag | 8104 | 切片入库、混合检索、重排 |
| Asset | videogenagent-asset | 8105 | 图片/视频素材生成与占位降级 |
| 前端 Dev | web | 5173 | Vite 开发服务，代理 `/workflow /content /llm /rag /asset/` → 8080 |

## 二、中间件台账（192.168.0.50）

| 中间件 | 地址 / 端口 | 用途 | 备注 |
| --- | --- | --- | --- |
| MySQL | 192.168.0.50:3306 / `video_agent` | 项目/角色/分镜结构化数据 | 连接池开启健康校验 |
| Redis | 192.168.0.50:6379 | 任务状态、轨迹、会话记忆；workflow db=1，content db=0 | 任务键 TTL 24h |
| PostgreSQL | 192.168.0.50:5432 / `video_agent_vector` | 向量存储（pgvector 后端） | Milvus 为备选后端 |
| Nacos | 192.168.0.50:8848 | 服务注册发现 | nacos/CHANGE_ME |
| Ollama | 192.168.0.50:11434 | 本地大模型（qwen2.5:1.5b / qwen3:4b / bge-m3） | CPU 推理，链路已留超时与降级 |
| RocketMQ | namesrv 192.168.0.50:9876 | 异步任务削峰重试 | topic `videogenagent_task`，group `videogenagent-consumer` |
| MongoDB | 192.168.0.50:27017 / `video_agent` | 草稿 / AI 原始非结构化产物 | authSource=admin |
| MinIO | API 19000 / Console 19001 | 素材对象存储（预留） | minioadmin/CHANGE_ME |
| Milvus | 192.168.0.50:19530 | 向量库备选后端 | root/CHANGE_ME |

## 三、启停与构建

### 1. 打包（打包前先停后端，避免 jar 被进程锁）

```powershell
# 停后端（按端口杀进程）
.\scripts\stop-services.ps1

# 编译打包（可带测试）
mvn -DskipTests install
```

### 2. 启动（下游 → 上游，每服务间隔 5s；日志落 `storage/logs/*.out.log|*.err.log`）

```powershell
.\scripts\start-services.ps1
```

启动后等待约 **35s** 再做健康检查，避免服务尚未注册完成误判。

### 3. 前端构建 / Dev

```powershell
cd web
# Node.js 已迁移到 D:\Program Files\nodejs（v22.23.2），需前置进 PATH
$env:PATH = "D:\Program Files\nodejs;$env:PATH"
npm run build      # 生产构建
# 或 npm run dev  # 开发预览，5173
```

## 四、健康检查与验收口径

### 1. 健康端点（六服务）

```powershell
# 逐个确认 UP（经网关直连均可）
GET http://127.0.0.1:8080/actuator/health
GET http://127.0.0.1:8101/actuator/health
GET http://127.0.0.1:8102/actuator/health
GET http://127.0.0.1:8103/actuator/health
GET http://127.0.0.1:8104/actuator/health
GET http://127.0.0.1:8105/actuator/health
```

### 2. 业务验收接口

| 检查项 | 接口 | 预期 |
| --- | --- | --- |
| 任务统计 | `GET /workflow/stats` | 返回总数/状态分布/成功率/平均耗时/token/工具调用 |
| 模型用量对比 | `GET /llm/model/usage` | 按模型分组：调用次数、成功率、token、平均耗时 |
| 评测报告 | `GET /workflow/eval/report` | 产物合格率 / 工具成功率 / 关键词命中率 / 耗时 token |
| 评测集 | `GET /workflow/eval/cases` | 离线回归基准用例清单 |
| 通用对话 | `POST /llm/chat` | 正常返回文本 + 用量 |
| 会话历史 | `GET /workflow/session/{sessionId}/messages` | 多轮消息按 taskId 关联 |

## 五、配置开关台账（均可回退）

| 开关 / 配置 | 默认 | 作用 | 回退口径 |
| --- | --- | --- | --- |
| `agent.react.mode` | `plan` | `plan` 计划驱动；`react` 模型自主选工具循环 | 切回 `plan` 即稳定回退 |
| `agent.react.max-steps` | 12 | ReAct 最大步数 | 调小防死循环 |
| `videogenagent.mq.enabled` | `true` | RocketMQ 异步解耦 | 关闭走本地线程池直执 |
| `asset.image-provider` | `placeholder` | `placeholder` 占位图；`remote` 远程文生图 | 未配置 base-url 自动降级占位 |
| `asset.video-provider` | `mock` | `mock` 关键帧占位；`remote` 远程视频（异步提交+轮询） | 失败/超时降级关键帧 |
| `content.mongo.enabled` | `true` | MongoDB 草稿落库 | 关闭跳过草稿，不阻断主链路 |
| `llm.provider` | `ollama` | `ollama` / `mock` / `openai` | 切 `mock` 离线兜底 |
| `report.enabled` | — | 定时报表与阈值预警 | 关闭停止定时聚合 |

## 六、降级与容错约定

- **模型不可达**：LLM 调用异常返回空内容，下游走占位结构兜底，不阻断编排主链路；失败计入模型用量统计。
- **RAG 繁忙/超时**：检索降级为空上下文，梗概仍可进入编剧流程。
- **素材远程失败**：图片回退占位图，视频回退关键帧图；未配置远程端点即走占位。
- **草稿落库失败**：记录警告并跳过，不影响主流程产物。
- **参数校验失败**：统一返回结构化 400（首条字段错误）；未捕获异常只返回通用文案「系统内部异常，请稍后重试」，详情带 traceId 记日志，内部异常文案不外泄。

## 七、故障排查

| 现象 | 优先排查 | 处置 |
| --- | --- | --- |
| 服务起不来 / 端口占用 | `stop-services.ps1` 是否残留进程；jar 锁 | 停干净后重新 `mvn install` |
| 解构/分镜长时间阻塞 | Ollama CPU 推理慢、read-timeout 600s | 等待；必要时换轻量模型；确认 .50 Ollama 可达 |
| 编排画布空态 | 任务状态 / 聚合接口 / 前端回填 | 查 `GET /workflow/task/{taskId}` 的 result 与 trajectory |
| 检索无召回 | 向量库连接、embed 模型、阈值/TopK | 看 RAG 日志与 `/rag/search` 调试；阈值过高先下调 |
| 任务卡在中间状态 | MQ 消费、线程池、下游 Feign 超时 | 查 RocketMQ 消费轨迹与 `storage/logs` 错误日志 |
| 500 且无内部详情 | 全局异常收口是否生效 | 带 traceId 检索服务日志定位根因 |

日志位置：`storage/logs/<service>.out.log` / `<service>.err.log`。

## 八、日志规范

- **级别**：`ERROR` 异常与降级；`WARN` 可降级但需关注；`INFO` 阶段流转与关键决策；`DEBUG` 模型输出长度/ token/耗时。
- **结构化字段**：日志应带 `taskId`、`traceId`、阶段（DECOMPOSING/DESIGNING/STORYBOARDING/IMAGING/VIDEOING）、模型名、耗时。
- **禁止**：日志/响应中打印密钥、连接串明文；前端响应不回堆栈与内部异常 message。
- **链路贯通**：手写 `traceId` 随任务消息透传跨 MQ 链路；不挂载 SkyWalking Java 探针，OAP 服务端预留。

## 九、发布与回退

1. 代码合并后本机打包，先在测试/演示环境按第三节启停回归。
2. 回归口径：六服务 health UP → `stats`/`model/usage`/`eval/report` 正常 → 端到端跑一条梗概确认产物落看板。
3. 回退：保留上一版本 jar；配置开关按第五节回退；中间件配置变更需记录台账。
4. 监控口径：关注成功率、平均耗时、token 成本、工具成功率、检索命中率；阈值越界由定时报表预警，Webhook（企微/钉钉/飞书）预留接入位。
