package com.videogenagent.workflow.dispatch;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 本地线程池下发实现（默认兜底）。
 *
 * <p>当 {@code videogenagent.mq.enabled=false}（或缺省）时生效，任务直接交由现有
 * 线程池执行，行为与改造前完全一致。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "videogenagent.mq.enabled", havingValue = "false", matchIfMissing = true)
public class LocalTaskDispatchGateway implements TaskDispatchGateway {

    private final TaskExecutor executor;

    @Override
    public void dispatch(TaskMessage message) {
        executor.execute(message);
    }
}
