package com.videogenagent.workflow.dispatch;

import com.videogenagent.workflow.mq.TaskProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * RocketMQ 下发实现（条件装配）。
 *
 * <p>当 {@code videogenagent.mq.enabled=true} 时生效：任务消息经 {@link TaskProducer}
 * 投递到 RocketMQ，由消费者异步执行。发送失败记录并抛出，上层可感知。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "videogenagent.mq.enabled", havingValue = "true")
public class RocketMqDispatchGateway implements TaskDispatchGateway {

    private final TaskProducer producer;

    @Override
    public void dispatch(TaskMessage message) {
        try {
            producer.send(message);
        } catch (Exception e) {
            log.error("[MQ] dispatch fail taskId={} route={} err={}", message.taskId(), message.route(), e.getMessage(), e);
            throw new IllegalStateException("任务投递 MQ 失败", e);
        }
    }
}
