package com.videogenagent.content.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * MongoDB 草稿存储开关与元数据。
 *
 * <p>连接 URI 由 Spring Data MongoDB 标准配置 {@code spring.data.mongodb.uri} 绑定；
 * 本类仅承载业务开关与库名，便于代码内按开关决定是否读写 Mongo。
 */
@Data
@Component
@ConfigurationProperties(prefix = "content.mongo")
public class MongoProperties {

    /** 是否启用 MongoDB 存储 */
    private boolean enabled = true;

    /** 库名 */
    private String database = "video_agent";
}
