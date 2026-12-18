# MongoDB 部署与对接说明（P2 非结构化存储）

> 落点：192.168.0.50。本机只做代码。
> 用途：存草稿、中间产物、人设/风格模板等非结构化 JSON；MySQL 仍保留业务结构化数据（项目/剧本/角色/分镜）。

## 一、启动（.50 本机，`deploy/middleware` 目录）

```powershell
docker compose --profile mongo up -d
docker compose ps
```

| 项 | 值 |
|---|---|
| 连接地址 | `192.168.0.50:27017` |
| 库名 | `video_agent` |
| 账号 / 密码 | `videoagent` / `CHANGE_ME`（authSource=admin） |
| 认证库 | `admin`（root 账号） |

### 初始化集合与索引

方式 A（推荐，首次启动自动执行）：把 `init-mongo.js` 挂进容器：

```yaml
mongodb:
  volumes:
    - mongo-data:/data/db
    - ./mongodb/init-mongo.js:/docker-entrypoint-initdb.d/init-mongo.js:ro
```

方式 B（手动）：进入 mongo shell 执行 `init-mongo.js` 内容。

## 二、后端对接（本机代码工程）

### 2.0 已落地的代码骨架（当前默认关闭）

content 模块已草稿存储抽象，**未引入 starter 依赖、不绑定 MongoDB 类型**，现有 MySQL 闭环不受影响：

| 类 | 职责 |
|---|---|
| `config/MongoProperties` | `content.mongo.*` 配置绑定，`enabled` 默认 `false` |
| `doc/Draft` | 草稿/中间产物 POJO，接入时补 `@Document`/`@Id` |
| `doc/DraftRepository` | 仓储抽象接口，接入时改为 `MongoRepository<Draft, String>` |

切换口径：`.50` MongoDB 就绪并按 2.1 引入 starter 后，置 `content.mongo.enabled=true`，补全仓储实现与索引。

### 2.1 Maven 依赖（使用模块 `pom.xml`，如 content 或新增模块）

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-mongodb</artifactId>
</dependency>
```

### 2.2 配置

并入 `application.yml`（见 `application.yml.snippet`）。

### 2.3 实体与 Repository 骨架

```java
// 实体：com.videogenagent.content.doc.Draft
@Document(collection = "drafts")
@Data
public class Draft {
    @Id
    private String id;
    private String projectId;
    private String taskId;
    private String bizType;     // script / character / storyboard / template
    private Object payload;     // 非结构化 JSON
    private LocalDateTime createdAt;
}

// Repository：com.videogenagent.content.repository.DraftRepository
public interface DraftRepository extends MongoRepository<Draft, String> {
    List<Draft> findByProjectIdOrderByCreatedAtDesc(String projectId);
    Optional<Draft> findByTaskId(String taskId);
}
```

### 2.4 与现有 MySQL 的边界

- MySQL：强结构、需事务/报表/关系约束的数据（`project/script/character_profile/storyboard`）。
- MongoDB：版本化草稿、AI 原始返回、模板锚点等 schema 松散、字段易变的数据。
- 不要把已落 MySQL 的分镜/角色再双写 Mongo，避免一致性问题。

## 三、验证口径

```powershell
# 端口通
Test-NetConnection 192.168.0.50 -Port 27017

# 容器内确认库与集合
docker exec -it mw-mongodb mongosh -u videoagent -p CHANGE_ME --authenticationDatabase admin video_agent
> show collections
> db.drafts.countDocuments()
```

后端启动后，调用一次草稿保存接口，确认 `drafts` 集合有文档、索引已建。

## 四、回退

- 停库：`docker compose --profile mongo down`（保留卷 `mongo-data` 不丢数据）。
- 代码侧移除 `spring-boot-starter-data-mongodb` 与 Mongo 配置即可回到纯 MySQL。
