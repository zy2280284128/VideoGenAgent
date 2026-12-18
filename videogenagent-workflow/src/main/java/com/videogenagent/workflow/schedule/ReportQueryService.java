package com.videogenagent.workflow.schedule;

import cn.hutool.json.JSONUtil;
import com.videogenagent.workflow.config.ReportProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 定时报表 / 预警查询服务：读取 {@link ReportScheduler} 落 Redis 的日报与最新告警，
 * 供后台运营看板展示成功率、成本、耗时与阈值越界情况。
 */
@Service
@RequiredArgsConstructor
public class ReportQueryService {

    private static final String REPORT_KEY_PREFIX = "wf:report:daily:";
    private static final String ALERT_KEY = "wf:alert:latest";

    private final StringRedisTemplate redisTemplate;
    private final ReportProperties props;

    /** 日报列表：按日期倒序，条目为任务统计快照 + 日期 */
    public List<Map<String, Object>> listDailyReports() {
        List<Map<String, Object>> list = new ArrayList<>();
        Set<String> keys = redisTemplate.keys(REPORT_KEY_PREFIX + "*");
        if (keys != null) {
            for (String key : keys) {
                String value = redisTemplate.opsForValue().get(key);
                if (value == null) continue;
                Map<String, Object> row = JSONUtil.parseObj(value);
                row.put("date", key.substring(REPORT_KEY_PREFIX.length()));
                list.add(row);
            }
        }
        list.sort((a, b) -> String.valueOf(b.get("date")).compareTo(String.valueOf(a.get("date"))));
        return list;
    }

    /** 最新一条告警；无越界记录时返回 null */
    public Map<String, Object> latestAlert() {
        String value = redisTemplate.opsForValue().get(ALERT_KEY);
        return value == null ? null : JSONUtil.parseObj(value);
    }

    /** 阈值与报表开关配置（Webhook 只回是否已配置，不回明文地址） */
    public Map<String, Object> thresholds() {
        Map<String, Object> m = new HashMap<>();
        m.put("enabled", props.isEnabled());
        m.put("dailyCron", props.getDailyCron());
        m.put("minSuccessRate", props.getMinSuccessRate());
        m.put("maxFailedCount", props.getMaxFailedCount());
        m.put("maxAvgElapsedMs", props.getMaxAvgElapsedMs());
        m.put("maxTotalTokens", props.getMaxTotalTokens());
        String webhook = props.getAlertWebhook();
        m.put("alertWebhook", webhook == null || webhook.isBlank() ? "none" : "configured");
        return m;
    }
}
