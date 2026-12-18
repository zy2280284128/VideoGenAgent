package com.videogenagent.workflow.schedule;

import cn.hutool.json.JSONUtil;
import com.videogenagent.workflow.config.ReportProperties;
import com.videogenagent.workflow.task.TaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 定时报表与阈值预警：周期性聚合任务成功率 / 耗时 / token 成本，越界触发告警。
 *
 * <p>告警通道：默认写日志并落 Redis 告警键；配置 {@code report.alert-webhook} 后向 Webhook 推送文本，
 * 可对接企业微信 / 钉钉 / 飞书机器人。报表与告警均带开关，关闭后不执行聚合。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReportScheduler {

    private static final String REPORT_KEY_PREFIX = "wf:report:daily:";
    private static final String ALERT_KEY = "wf:alert:latest";
    private static final Duration REPORT_TTL = Duration.ofDays(30);

    private final TaskService taskService;
    private final ReportProperties props;
    private final StringRedisTemplate redisTemplate;
    private final RestClient.Builder restClientBuilder;

    /** 每日日报：聚合统计 → 落 Redis → 阈值检查告警 */
    @Scheduled(cron = "${report.daily-cron:0 0 8 * * ?}")
    public void dailyReport() {
        if (!props.isEnabled()) {
            return;
        }
        Map<String, Object> stats = taskService.stats();
        String date = LocalDate.now().toString();
        redisTemplate.opsForValue().set(REPORT_KEY_PREFIX + date, JSONUtil.toJsonStr(stats), REPORT_TTL);

        log.info("[日报] 任务统计 date={} total={} done={} failed={} running={} 成功率={} 平均耗时={}ms token={} 工具调用={}",
                date, stats.get("totalTasks"), stats.get("doneCount"), stats.get("failedCount"),
                stats.get("runningCount"), stats.get("successRate"), stats.get("avgElapsedMs"),
                stats.get("totalTokens"), stats.get("totalToolCalls"));

        List<String> breaches = checkThresholds(stats);
        if (!breaches.isEmpty()) {
            raiseAlert(date, breaches, stats);
        }
    }

    /** 阈值检查：返回越界项描述清单（空表示正常） */
    private List<String> checkThresholds(Map<String, Object> stats) {
        List<String> breaches = new ArrayList<>();
        double successRate = num(stats.get("successRate"));
        long failed = num(stats.get("failedCount"));
        long avgElapsed = num(stats.get("avgElapsedMs"));
        long totalTokens = num(stats.get("totalTokens"));

        if (successRate < props.getMinSuccessRate()) {
            breaches.add(String.format("成功率 %.2f 低于下限 %.2f", successRate, props.getMinSuccessRate()));
        }
        if (failed > props.getMaxFailedCount()) {
            breaches.add(String.format("失败任务 %d 超过上限 %d", failed, props.getMaxFailedCount()));
        }
        if (avgElapsed > props.getMaxAvgElapsedMs()) {
            breaches.add(String.format("平均耗时 %dms 超过上限 %dms", avgElapsed, props.getMaxAvgElapsedMs()));
        }
        if (totalTokens > props.getMaxTotalTokens()) {
            breaches.add(String.format("token 总量 %d 超过上限 %d", totalTokens, props.getMaxTotalTokens()));
        }
        return breaches;
    }

    /** 告警：日志 + Redis 告警键；配置 Webhook 时推送文本 */
    private void raiseAlert(String date, List<String> breaches, Map<String, Object> stats) {
        String content = String.format("[任务预警] %s\n%s\n指标：%s", date, String.join("\n", breaches), JSONUtil.toJsonStr(stats));
        log.warn("[预警] {}", content);
        redisTemplate.opsForValue().set(ALERT_KEY, JSONUtil.toJsonStr(Map.of(
                "date", date, "breaches", breaches, "stats", stats, "ts", System.currentTimeMillis())));

        String webhook = props.getAlertWebhook();
        if (webhook != null && !webhook.isBlank()) {
            try {
                restClientBuilder.build().post().uri(webhook)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .body(Map.of("msgtype", "text", "text", Map.of("content", content)))
                        .retrieve().body(String.class);
                log.info("[预警] Webhook 推送完成");
            } catch (Exception e) {
                log.error("[预警] Webhook 推送失败: {}", e.getMessage());
            }
        }
    }

    private long num(Object o) {
        if (o == null) return 0L;
        try {
            return Long.parseLong(String.valueOf(o));
        } catch (NumberFormatException e) {
            try {
                return (long) Double.parseDouble(String.valueOf(o));
            } catch (NumberFormatException ex) {
                return 0L;
            }
        }
    }
}
