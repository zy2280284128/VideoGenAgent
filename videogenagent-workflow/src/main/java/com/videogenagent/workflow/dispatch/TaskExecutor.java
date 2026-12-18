package com.videogenagent.workflow.dispatch;

import com.videogenagent.common.trace.TraceUtil;
import com.videogenagent.workflow.agent.AgentRunner;
import com.videogenagent.workflow.service.PipelineRunner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 任务执行器：按 {@link TaskMessage#route()} 分发到 Agent 编排或固定流水线，
 * 并负责 traceId 的 MDC 绑定与清理。本地线程池兜底与 MQ 消费者共用。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TaskExecutor {

    private final AgentRunner agentRunner;
    private final PipelineRunner pipelineRunner;

    public void execute(TaskMessage message) {
        if (message.traceId() != null && !message.traceId().isBlank()) {
            org.slf4j.MDC.put(TraceUtil.MDC_KEY, message.traceId());
        }
        try {
            switch (message.route()) {
                case TaskMessage.ROUTE_PIPELINE -> pipelineRunner.pipeline(message.taskId(), message.synopsis(),
                        message.episodeCount(), message.episodeDuration());
                case TaskMessage.ROUTE_AGENT -> agentRunner.runAgent(message.taskId(), message.synopsis(),
                        message.episodeCount(), message.episodeDuration(), message.sessionId());
                default -> log.warn("未知任务路由 {}，按 Agent 编排执行 taskId={}", message.route(), message.taskId());
            }
        } finally {
            TraceUtil.clearMdc();
        }
    }
}
