package com.videogenagent.workflow.task;

import cn.hutool.core.util.IdUtil;
import cn.hutool.json.JSONUtil;
import com.videogenagent.common.trace.TraceUtil;
import com.videogenagent.workflow.agent.UsageSnapshot;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class TaskService {

    private static final String KEY_PREFIX = "wf:task:";
    /** 任务在 Redis 保留时长，过期自动清理，避免长期驻留 */
    private static final Duration TTL = Duration.ofHours(24);
    private final StringRedisTemplate redisTemplate;

    public String create() {
        String taskId = IdUtil.fastSimpleUUID();
        TaskDTO task = new TaskDTO();
        task.setTaskId(taskId);
        task.setStatus("QUEUED");
        task.setTraceId(TraceUtil.traceId());
        save(task);
        return taskId;
    }

    public void bindProject(String taskId, Long projectId) {
        TaskDTO task = get(taskId);
        if (task != null) {
            task.setProjectId(projectId);
            save(task);
        }
    }

    public void update(String taskId, String status, String message, Object result) {
        TaskDTO task = get(taskId);
        if (task != null) {
            task.setStatus(status);
            task.setMessage(message);
            // 仅在显式传入产物时覆盖；中间阶段传 null 不应清空已落库的聚合结果
            if (result != null) {
                task.setResult(result);
            }
            save(task);
        }
    }

    /** 累计一次工具/模型调用的用量与耗时 */
    public void recordToolCall(String taskId, UsageSnapshot usage, long elapsedMs) {
        TaskDTO task = get(taskId);
        if (task == null) {
            return;
        }
        task.setToolCalls(task.getToolCalls() + 1);
        task.setElapsedMs(task.getElapsedMs() + elapsedMs);
        if (usage != null) {
            task.setTotalTokens(task.getTotalTokens() + usage.getTotalTokens());
        }
        save(task);
    }

    public TaskDTO get(String taskId) {
        String value = redisTemplate.opsForValue().get(KEY_PREFIX + taskId);
        return value == null ? null : JSONUtil.toBean(value, TaskDTO.class);
    }

    /**
     * 任务聚合统计：遍历 Redis 任务键，汇总状态分布、成功率、平均耗时、token 与工具调用。
     * 供成功率 / 成本观测看板（岗 A）使用；demo 规模下 keys 扫描可接受，生产可换 scan 游标。
     */
    public Map<String, Object> stats() {
        Map<String, Object> out = new HashMap<>();
        Set<String> keys = redisTemplate.keys(KEY_PREFIX + "*");
        int total = 0, done = 0, failed = 0, running = 0;
        long elapsedSum = 0, tokenSum = 0, toolCalls = 0;
        if (keys != null) {
            for (String key : keys) {
                TaskDTO t = get(key.substring(KEY_PREFIX.length()));
                if (t == null) {
                    continue;
                }
                total++;
                elapsedSum += t.getElapsedMs();
                tokenSum += t.getTotalTokens();
                toolCalls += t.getToolCalls();
                switch (t.getStatus() == null ? "" : t.getStatus()) {
                    case "DONE" -> done++;
                    case "FAILED" -> failed++;
                    default -> running++;
                }
            }
        }
        int finished = done + failed;
        out.put("totalTasks", total);
        out.put("doneCount", done);
        out.put("failedCount", failed);
        out.put("runningCount", running);
        out.put("successRate", finished == 0 ? 0 : Math.round(done * 1000.0 / finished) / 1000.0);
        out.put("avgElapsedMs", finished == 0 ? 0 : elapsedSum / finished);
        out.put("totalTokens", tokenSum);
        out.put("totalToolCalls", toolCalls);
        return out;
    }

    private void save(TaskDTO task) {
        redisTemplate.opsForValue().set(KEY_PREFIX + task.getTaskId(), JSONUtil.toJsonStr(task), TTL);
    }
}
