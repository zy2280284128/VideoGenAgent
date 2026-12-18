package com.videogenagent.workflow.agent;

import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 推理轨迹持久化：轨迹条目写入 Redis，支持事后查询与评测。
 */
@Component
@RequiredArgsConstructor
public class TrajectoryStore {

    private static final String KEY_PREFIX = "wf:trace:";
    /** 轨迹在 Redis 保留时长，与任务对齐 */
    private static final Duration TTL = Duration.ofHours(24);
    private final StringRedisTemplate redisTemplate;

    /** 追加一条轨迹 */
    public void append(String taskId, TrajectoryEntry entry) {
        List<TrajectoryEntry> all = list(taskId);
        all.add(entry);
        redisTemplate.opsForValue().set(KEY_PREFIX + taskId, JSONUtil.toJsonStr(all), TTL);
    }

    /** 读取全部轨迹（按步骤顺序） */
    public List<TrajectoryEntry> list(String taskId) {
        String value = redisTemplate.opsForValue().get(KEY_PREFIX + taskId);
        if (value == null || value.isBlank()) {
            return new ArrayList<>();
        }
        return JSONUtil.parseArray(value).toList(TrajectoryEntry.class);
    }
}
