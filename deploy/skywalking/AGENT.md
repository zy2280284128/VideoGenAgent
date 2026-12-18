# 链路追踪接入指南

## 一、口径

本工程默认**不挂载 SkyWalking Java 探针（agent）**，链路标识走**手写 traceId** 贯通：

```
前端 / 调用方
   │  X-Trace-Id（缺省由网关生成）
   ▼
Gateway  TraceHeaderFilter  ──注入下游请求头 / 回写响应头
   │  X-Trace-Id
   ▼
业务服务  TraceFilter（入口）── resolve 沿用/生成 traceId，绑定 MDC，响应回写
   │  FeignTraceInterceptor ── 从 MDC 取 traceId 写入下游请求头
   ▼
下游服务 TraceFilter ── 沿用请求头 traceId，继续透传
```

- 链路标识：手写 UUID 短码（16 位），贯穿请求头 → MDC → Feign → 日志。
- 日志关联：各服务日志 pattern 已输出 `[%X{traceId:-}]`，按 traceId 可在日志中定位整条链路。
- 兼容探针：`TraceUtil` 优先读取 SkyWalking `TraceContext` 的 traceId；将来若挂载探针，两套口径自动兼容。

## 二、SkyWalking OAP + UI（预留，可选）

链路数据自动采集服务端在 `deploy/skywalking/docker-compose.yml` 预留，demo 用内置 H2：

```bash
cd deploy/skywalking
docker compose up -d
```

- OAP gRPC 上报端口：`11800`
- UI 地址：`http://<host>:8088`

> 当前默认不挂探针，应用不会向 OAP 自动上报调用链；OAP/UI 作为后续接入预留。

## 三、代码内链路标识

| 组件 | 职责 |
|---|---|
| `TraceUtil` | 取/生成 traceId，绑定 MDC；优先探针上下文，缺省手写短码 |
| `TraceFilter`（common，自动装配） | 服务入口沿用/生成 traceId，绑定 MDC、响应回写、结束清理 |
| `FeignTraceInterceptor`（common，自动装配） | Feign 调用从 MDC 取 traceId 写入 `X-Trace-Id` 头 |
| `TraceHeaderFilter`（gateway） | 网关入口缺 traceId 时生成，注入下游请求头并回写响应头 |
| `R` 响应体 | 构造时回填当前 traceId，便于前端联调对齐 |

## 四、验证

1. 依次启动各微服务（`.\scripts\start-services.ps1`）。
2. 触发一次 `POST /workflow/run`。
3. 响应头与响应体 `traceId` 一致；各服务日志 `[%X{traceId}]` 可按该值串起 gateway → workflow → content/llm/rag/asset 全链路。

## 五、可选：挂载 SkyWalking 探针（自动链路上报）

若后续需要把调用链自动上报到 OAP：

1. 下载 9.7.0（与工程内 `apm-toolkit-trace` 版本一致）：
   https://archive.apache.org/dist/skywalking/java-agent/9.7.0/apache-skywalking-java-agent-9.7.0.tgz
2. 解压到 `deploy/skywalking/agent/`，保留 `skywalking-agent.jar` 与 `config/`、`plugins/`。
3. 各服务 JVM 追加探针参数：

```
-javaagent:D:/workplace/videogenagent/deploy/skywalking/agent/skywalking-agent.jar
-Dskywalking.agent.service-name=<服务名>
-Dskywalking.collector.backend-service=192.168.0.50:11800
-Dskywalking.agent.instance-name=<服务名>-1
```

| 服务 | 端口 | service-name |
|---|---|---|
| gateway | 8080 | videogenagent-gateway |
| workflow | 8101 | videogenagent-workflow |
| content | 8102 | videogenagent-content |
| llm | 8103 | videogenagent-llm |
| rag | 8104 | videogenagent-rag |
| asset | 8105 | videogenagent-asset |

## 六、排错

- 日志无 traceId：确认入口 `TraceFilter` 已被自动装配（common 引入即生效），日志 pattern 使用了 `%X{traceId}`。
- Feign 下游链路断：检查 `FeignTraceInterceptor` Bean 注册、下游请求头是否带 `X-Trace-Id`。
- 挂载探针后 UI 看不到服务：检查探针 `backend-service` 地址与 11800 连通性、OAP 容器日志。
