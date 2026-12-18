package com.videogenagent.workflow.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 定时报表与阈值预警配置（岗 A：成功率 / 成本 / 耗时监控看板）。
 *
 * <p>日报按 {@code dailyCron} 聚合任务统计；任一指标越界触发告警。
 * {@code alertWebhook} 留空时只记录日志并写 Redis 告警键，非空时 POST 文本到 Webhook（企业微信 / 钉钉 / 飞书机器人）。
 */
@Data
@ConfigurationProperties(prefix = "report")
public class ReportProperties {

    /** 是否启用定时报表 */
    private boolean enabled = true;

    /** 日报 Cron 表达式，默认每天 08:00 */
    private String dailyCron = "0 0 8 * * ?";

    /** 成功率下限：低于该值触发告警 */
    private double minSuccessRate = 0.7;

    /** 失败任务数上限：超过触发告警 */
    private int maxFailedCount = 10;

    /** 平均耗时上限（毫秒）：超过触发告警 */
    private long maxAvgElapsedMs = 300_000L;

    /** 周期 token 总量上限：超过触发告警 */
    private long maxTotalTokens = 100_000L;

    /** 告警 Webhook 地址（留空仅记录日志） */
    private String alertWebhook = "";
}
