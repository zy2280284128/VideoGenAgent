# Agent / AI 开发岗位技能点 —— 工程对照与学习指引

> 本文件把当前微服务工程的代码，逐条对应到 Agent / AI 开发岗位 JD 中的高频技能点，
> 便于通过读代码理解开发流程与应用点，也可作为面试讲解提纲。
> 实现路线：**手写原理为主**，不依赖 Agent 框架封装，每一步数据流转可见。

## 一、岗位高频技能点对照总表

| 岗位技能点 | 工程落地 | 关键代码位置 | 学习要点 |
|---|---|---|---|
| Prompt 工程 / 模板化 | 系统提示词与变量分离，占位符渲染，few-shot 挂载 | `videogenagent-llm/.../prompt/PromptTemplate.java`、`service/LlmService.java` | 系统/用户消息分层；`{{var}}` 占位；示例示例对输出的约束作用 |
| 结构化输出 | 约束模型只输出 JSON，适配层容错解析（剥离围栏、兼容平铺/字符串） | `llm/service/LlmService.java`（parse/parseCharacters/parseStoryboards） | 模型输出不稳定时的兜底策略；JSON 截取与类型宽容转换 |
| 结果校验 / 自我反思（Reflection） | 校验产物非空与必填字段，不合格记录反思并按策略重试 | `workflow/agent/AgentRunner.java`（reflect/callToolWithRetry） | 生成结果的完整性校验；失败重试与错误恢复 |
| 工具调用（Function Calling） | 工具注册表 + 工具描述 + 参数抽取 + 执行回填 | `workflow/agent/`：`ToolSpec`、`ToolExecutor`、`ToolResult`、`ToolRegistry`、`AgentToolsConfig` | 工具元数据 schema；模型选工具→抽参数→执行→结果回填的闭环 |
| ReAct / Plan-and-Execute 编排 | 规划→行动→观察→反思的 Agent 循环，替代固定流水线 | `workflow/agent/AgentRunner.java` | Thought/Action/Observation/Reflection 范式；计划驱动与模型自主决策的区别 |
| 记忆 / 上下文管理 | 短期记忆（会话内产物累积）+ 长期记忆（RAG 跨任务召回） | `workflow/agent/AgentContext.java`、`AgentRunner.java`（remember/recall） | 短期上下文与长期记忆分层；上下文在节点间的传递 |
| RAG 全链路 | 文本切分 → 向量化 → 元数据过滤 → 阈值检索 → 上下文拼接 | `rag/service/ChunkService.java`、`rag/service/RagService.java` | Chunking 策略；bizType 过滤；相似度阈值；grounding 拼接进 Prompt 降低幻觉 |
| 向量数据库 | pgvector 入库、HNSW 索引、余弦相似度检索 | `rag/config/RagSchemaInitializer.java`、`rag/service/RagService.java` | 向量列维度（bge-m3=1024）；距离算子 `<=>`；索引类型 |
| 轨迹与成本观测 | 每步思考/工具/观察/反思落 Redis，累计 token 与耗时 | `workflow/agent/TrajectoryEntry.java`、`TrajectoryStore.java`、`task/TaskService.java` | Agent 轨迹（Trajectory）采集；token 成本与耗时统计；事后评测数据基础 |
| 异步任务编排 | 异步线程池执行任务，状态机 + Redis 持久化 | `workflow/service/PipelineRunner.java`、`workflow/config/AsyncConfig.java`、`task/TaskService.java` | 长任务异步化；任务状态流转；结果回写与轮询 |
| 服务间集成 | Feign 声明式调用 + 负载均衡 + 链路透传 | `workflow/client/*`、`common/feign/FeignTraceInterceptor.java` | 微服务边界划分；Feign 契约；traceId 跨服务透传 |
| 链路追踪 | SkyWalking agent 字节码注入，traceId 贯穿日志与响应 | `deploy/skywalking/`、`common/trace/TraceUtil.java` | 调用链采集；跨服务串排障；观测体系 |

## 二、Agent 核心概念在本工程的落点

### 1. Prompt 模板（Prompt Engineering）

- `PromptTemplate`：持有系统模板与 few-shot 示例，`renderSystem(vars)` 替换 `{{var}}` 占位，`buildMessages(vars)` 组装 system + 示例消息。
- `LlmService` 三段任务（解构 / 角色 / 分镜）各自定义模板，业务消息追加在模板之后。
- **可拓展**：把模板外置到 Nacos 配置或资源文件，做版本管理与 A/B 调优。

### 2. Function Calling 工具体系（手写实现）

| 角色 | 类 | 职责 |
|---|---|---|
| 工具定义 | `ToolSpec` | 名称、用途描述、参数 schema、执行器回调 |
| 执行器 | `ToolExecutor` | 函数式接口，入参参数表，返回 `ToolResult` |
| 执行结果 | `ToolResult` | 成功标志、产物、备注、耗时、用量快照 |
| 注册表 | `ToolRegistry` | 注册 / 按名查找 / 列出 / 汇总工具清单文本 |
| 工具装配 | `AgentToolsConfig` | 把内容/模型/检索/素材下游能力封装为工具并注册 |

已注册工具：`create_project`、`save_script`、`save_characters`、`save_storyboards`、
`remember`、`recall`、`draw_image`、`clip_video`、`llm_decompose`、`llm_characters`、`llm_storyboard`。

> 对应成熟框架：`ToolSpec` ≈ LangChain `Tool` / OpenAI `function` / Spring AI `@Tool`；
> `ToolRegistry` ≈ Toolkit / ToolManager。

### 3. ReAct 编排循环（AgentRunner）

执行阶段与轨迹阶段一一对应：

1. **THOUGHT**：理解目标，明确当前阶段产出；
2. **ACTION**：从注册表选取工具，传入参数执行；
3. **OBSERVATION**：记录工具返回的产物与用量；
4. **REFLECTION**：校验产物完整性，不合格记录反思并最多重试 `MAX_RETRY` 次。

> 本骨架为稳定采用“计划驱动 + 反思校验”，工具由阶段计划选定；
> 注册表已具备按名调度能力，后续可替换为模型每步自主决策工具（纯 ReAct）。
> 对应框架：`AgentRunner` ≈ LangChain `AgentExecutor` / LangGraph `StateGraph` 节点流转。

### 4. 记忆分层

- **短期记忆**：`AgentContext.memory` 保存本次任务的大纲、角色、分镜等中间产物，供后续节点读取。
- **长期记忆**：角色人设/语料经 `remember` 工具写入 RAG，跨任务按相似度 `recall` 召回。
> 对应框架：`AgentContext` ≈ ChatMemory / ConversationBufferMemory。

### 5. RAG 链路

- **Ingestion**：`ChunkService` 按固定长度 + 重叠窗口切分；逐片段向量化后写入 `kb_doc`。
- **Retrieval**：`RagService.search` 按 `biz_type` 过滤、相似度阈值过滤、TopK 排序。
- **Grounding**：`buildContext` 把召回片段拼成上下文文本，供编剧 Prompt 引用。

### 6. 轨迹与成本观测

- `TrajectoryEntry`：步骤、阶段、工具、入参、观察结果、反思备注、用量、耗时、时间戳。
- `TrajectoryStore`：轨迹写入 Redis（`wf:trace:{taskId}`），支持事后查询与评测。
- `TaskDTO`：累计 `totalTokens / elapsedMs / toolCalls`，任务接口可直接查看。
- 前端面板 `web/src/components/TrajectoryPanel.vue`：消费 `/workflow/task/{id}` 回填的 `trajectory`，按 Thought/Action/Observation/Reflection 阶段色标渲染时间线，顶部汇总工具次数 / token / 总耗时，每条展示工具名、入参、观察摘要与本次模型用量。

## 三、与主流框架术语对照

| 本工程手写概念 | LangChain / LangGraph | Spring AI | 说明 |
|---|---|---|---|
| `ToolSpec` + `ToolExecutor` | Tool / @tool | @Tool | 工具定义与执行回调 |
| `ToolRegistry` | Toolkit | ToolCallbackRegistry | 工具注册与查找中心 |
| `AgentRunner` 循环 | AgentExecutor / StateGraph | ChatClient + 工具回调 | 编排与状态流转 |
| `AgentContext.memory` | ConversationBufferMemory | ChatMemory | 会话上下文累积 |
| `ChunkService` | TextSplitter | DocumentReader/Splitter | 文档切分 |
| `RagService.search` | Retriever | VectorStore | 向量检索 |
| `TrajectoryStore` | LangSmith traces | Observation 记录 | 执行轨迹与可观测 |

## 四、本地验证步骤

```powershell
# 1. 打包
mvn -DskipTests clean package

# 2. 启动依赖与服务（保持终端常驻，纯 java -jar，不挂探针）
.\scripts\start-services.ps1

# 3. 提交 Agent 编排任务
POST http://127.0.0.1:8080/workflow/run
{ "synopsis": "小猪小猫打架，争夺屋檐地盘" }

# 4. 轮询任务状态 / 用量 / 轨迹
GET  http://127.0.0.1:8080/workflow/task/{taskId}
GET  http://127.0.0.1:8080/workflow/task/{taskId}/trajectory

# 对照：固定流水线路径
POST http://127.0.0.1:8080/workflow/run-pipeline
{ "synopsis": "..." }
```

RAG 单服务自测（需 llm 已启动提供向量化）：

```powershell
# 入库
POST http://127.0.0.1:8104/rag/upsert
{ "bizType":"character", "refId":"小猪", "title":"小猪", "content":"..." }

# 检索 / 上下文
POST http://127.0.0.1:8104/rag/search
POST http://127.0.0.1:8104/rag/context
```

## 五、预留扩展（未在本轮落地）

- **MCP / A2A 协议**：工具层已抽象，可对接 Model Context Protocol 或 Agent-to-Agent 通信标准。
- **多智能体协作**：在 Supervisor 模式下拆分编剧/分镜/美术等专职 Agent，经消息总线协作。
- **评测体系**：基于轨迹统计工具链成功率、任务完成度、产物合格率，接入自动化评测流水线。
- **真实出图 / 视频**：`draw_image` / `clip_video` 适配层预留，接 ComfyUI 或外部视频模型即可替换占位实现。
- **模型自主选工具**：把工具清单写入系统提示词，由模型返回工具名与参数，Agent 循环解析执行（纯 ReAct）。
