# RocketMQ 部署与对接说明（P1 异步解耦）

> 落点：192.168.0.50。本机只做代码，不在本机装 MQ。
> 用途：把当前 `@Async` 线程池 + Redis 轮询的长任务，演进为 MQ 下发 → 消费执行 → 回执回写，支持削峰、失败重投、死信。

## 一、前置确认

在 .50 本机确认 Docker Desktop 已安装并运行（`docker version` 能看到 Server 版本）。若 .50 没有 Docker，见第四节原生安装备选。

## 二、启动（在 .50 本机，`deploy/middleware` 目录执行）

```powershell
# 拉起 NameServer + Broker + Dashboard
docker compose --profile mq up -d

# 查看状态 / 日志
docker compose ps
docker logs -f mw-rocketmq-broker
```

| 组件 | 地址 | 说明 |
|---|---|---|
| NameServer | `192.168.0.50:9876` | 注册与路由发现 |
| Broker | `192.168.0.50:10911` | 消息存储与投递 |
| Proxy | `192.168.0.50:18080` | 5.0 协议接入端口 |
| Dashboard | `http://192.168.0.50:8089` | 控制台，查 topic/消息/消费进度 |

## 三、后端对接（在本机代码工程改）

### 3.0 已落地的代码（原生客户端，当前默认本地兜底）

workflow 模块已落地与 MQ 解耦的下发链路，**采用原生 `rocketmq-client`**（不引 starter，避免 starter 对 Boot 3 的自动配置兼容问题），现有闭环不受影响：

| 类 | 职责 |
|---|---|
| `config/MqProperties` | `videogenagent.mq.*` 配置绑定，`enabled` 默认 `false`，含 `access-key/secret-key` |
| `dispatch/TaskMessage` | 任务消息载体（taskId/route/synopsis/traceId） |
| `dispatch/TaskDispatchGateway` | 下发网关接口，屏蔽本地线程池 / MQ 两种后端 |
| `dispatch/LocalTaskDispatchGateway` | 默认实现，`enabled=false`（缺省）时生效，直接走现有线程池 |
| `dispatch/RocketMqDispatchGateway` | MQ 实现，`enabled=true` 时生效，调 `TaskProducer` 投递 |
| `dispatch/TaskExecutor` | 共享执行器：按 route 分发到 Agent / Pipeline，绑定并清理 MDC traceId |
| `mq/TaskProducer` | 条件装配 Bean；`DefaultMQProducer` + `AclClientRPCHook`，Jackson 序列化消息 |
| `mq/TaskConsumer` | 条件装配 Bean；`DefaultMQPushConsumer` 订阅 topic，反序列化后交 `TaskExecutor` |
| `service/WorkflowService` | 任务统一经 `dispatchGateway.dispatch(...)` 下发，traceId 随消息透传 |

切换口径：把 `videogenagent.mq.enabled` 置 `true` 即切到 MQ 收发；`false`/缺省回本地线程池兜底。

### 3.1 Maven 依赖（`videogenagent-workflow/pom.xml`，已引入）

> 原生客户端 4.9.8 + ACL 模块；Boot 3 下手动构建 Producer/Consumer，不依赖 starter 自动装配。

```xml
<dependency>
    <groupId>org.apache.rocketmq</groupId>
    <artifactId>rocketmq-client</artifactId>
    <version>4.9.8</version>
</dependency>
<dependency>
    <groupId>org.apache.rocketmq</groupId>
    <artifactId>rocketmq-acl</artifactId>
    <version>4.9.8</version>
</dependency>
```

### 3.2 配置

`videogenagent-workflow/src/main/resources/application.yml` 已含 `videogenagent.mq` 段；Broker 开启 ACL 时填 `access-key/secret-key`，留空按无 ACL 接入。

### 3.3 ACL 注入方式（代码已实现）

```java
RPCHook hook = null;
if (StringUtils.hasText(props.getAccessKey())) {
    hook = new AclClientRPCHook(new SessionCredentials(props.getAccessKey(), props.getSecretKey()));
}
DefaultMQProducer producer = new DefaultMQProducer(group, hook);
```

### 3.4 ACL 接入（已实证通过）

- 实测 Broker 10911 **开启 ACL**，凭据 `videoagent / CHANGE_ME`，填入 `videogenagent.mq.access-key/secret-key`。
- Producer/Consumer 通过 `AclClientRPCHook` 注入凭据；投递 `SEND_OK`，Consumer 拉取同 taskId 执行。
- 回退：`videogenagent.mq.enabled=false` 切回本地线程池兜底。

### 3.5 与现有链路的衔接

- 现状：`WorkflowController.run` → `@Async("workflowExecutor")` 跑 `AgentRunner`，结果写 Redis `wf:task:{id}`，前端 1.5s 轮询。
- 演进：Controller 只落任务记录并 `sendTask`；Consumer 收到消息后执行编排；任务状态/轨迹仍写 Redis，前端轮询口径不变。
- 灰度：先保留线程池路径作为兜底，MQ 路径通过配置开关 `videogenagent.mq.enabled=true/false` 切换。

## 四、原生安装备选（.50 无 Docker 时）

1. 下载 RocketMQ 5.3.1 二进制包（Windows 用 zip 或 WSL2），解压到如 `D:\rocketmq`。
2. 启动 NameServer：`mqnamesrv.cmd`（默认 9876）。
3. 启动 Broker：`mqbroker.cmd -n 127.0.0.1:9876`，配置 `broker.conf` 的 `brokerIP1=192.168.0.50`（否则客户端拿到内网容器/错误 IP）。
4. Dashboard 单独 jar 启动：`java -jar rocketmq-dashboard.jar --rocketmq.namesrv.addr=192.168.0.50:9876`，端口 8089。
5. 关闭内存占用：在 `runbroker.cmd` 调小 `-Xms1g -Xmx1g`。

## 五、验证口径

```powershell
# 1. 端口通
Test-NetConnection 192.168.0.50 -Port 9876
Test-NetConnection 192.168.0.50 -Port 10911

# 2. 控制台能打开：http://192.168.0.50:8089
# 3. 后端启动日志无 “connect to namesrv failed”；发一条消息后，Dashboard 可见 topic 与消费进度。
# 4. 投递一条任务，观察 Redis wf:task:{id} 状态由 PENDING → RUNNING → SUCCESS/FAIL。
```

## 六、回退

- 关闭 MQ：`docker compose --profile mq down`；代码侧把 `videogenagent.mq.enabled=false`，回到线程池路径。
- 数据持久化：Broker 消息默认在容器卷内；如需重启不丢，给 broker 挂载宿主机目录（参考 compose 后续补充）。
