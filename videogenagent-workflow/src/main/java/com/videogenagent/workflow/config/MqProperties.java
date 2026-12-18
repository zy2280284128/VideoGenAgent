package com.videogenagent.workflow.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 消息队列对接配置。
 *
 * <p>{@code enabled=false}：任务走本地线程池兜底（默认闭环）；
 * {@code enabled=true}：走 RocketMQ 收发。
 * 若 Broker 开启 ACL，在 {@code access-key}/{@code secret-key} 填入账号；留空则按无 ACL 接入。
 */
@Data
@ConfigurationProperties(prefix = "videogenagent.mq")
public class MqProperties {

    /** 是否启用 MQ 异步链路：false=本地线程池兜底，true=走 RocketMQ 收发 */
    private boolean enabled = false;

    /** NameServer 地址（.50:9876） */
    private String nameServer = "192.168.0.50:9876";

    /** 任务消息 topic */
    private String topic = "videogenagent_task";

    /** 生产者组 */
    private String producerGroup = "videogenagent-producer";

    /** 消费者组 */
    private String consumerGroup = "videogenagent-consumer";

    /** ACL 访问密钥（留空表示 Broker 未开 ACL） */
    private String accessKey = "";

    /** ACL 密钥 */
    private String secretKey = "";

    /** 消费最小线程数 */
    private int consumerMinThreads = 4;

    /** 消费最大线程数 */
    private int consumerMaxThreads = 8;

    /** 最大重试次数：超过后视为进入死信，记录告警并兜底标记任务 FAILED */
    private int maxReconsumeTimes = 5;

    /** 单条消息消费超时（分钟） */
    private int consumeTimeoutMinutes = 30;
}
