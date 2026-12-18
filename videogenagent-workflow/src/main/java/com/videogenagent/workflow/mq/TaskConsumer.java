package com.videogenagent.workflow.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.videogenagent.workflow.config.MqProperties;
import com.videogenagent.workflow.dispatch.TaskExecutor;
import com.videogenagent.workflow.dispatch.TaskMessage;
import com.videogenagent.workflow.task.TaskDTO;
import com.videogenagent.workflow.task.TaskService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.acl.common.AclClientRPCHook;
import org.apache.rocketmq.acl.common.SessionCredentials;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.client.exception.MQClientException;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.remoting.RPCHook;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * RocketMQ 消费者（原生客户端，条件装配）。
 *
 * <p>订阅任务 topic，反序列化消息后交由 {@link TaskExecutor} 按路由执行：
 * <ul>
 *   <li>逐条容错：单条失败不阻塞同批其他消息；</li>
 *   <li>失败重投：业务异常返回 {@code RECONSUME_LATER}，由 Broker 按重试队列重新投递；</li>
 *   <li>死信兜底：重试次数达到 {@code maxReconsumeTimes} 后记录死信告警，并兜底把任务标记 FAILED；</li>
 *   <li>任务状态仍写 Redis（wf:task:{taskId}），前端轮询口径不变。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "videogenagent.mq.enabled", havingValue = "true")
public class TaskConsumer {

    private final MqProperties props;
    private final ObjectMapper objectMapper;
    private final TaskExecutor executor;
    private final TaskService taskService;
    private DefaultMQPushConsumer consumer;

    @PostConstruct
    public void init() throws MQClientException {
        consumer = new DefaultMQPushConsumer(aclHook());
        consumer.setConsumerGroup(props.getConsumerGroup());
        consumer.setNamesrvAddr(props.getNameServer());
        consumer.setConsumeThreadMin(props.getConsumerMinThreads());
        consumer.setConsumeThreadMax(props.getConsumerMaxThreads());
        consumer.setConsumeTimeout(props.getConsumeTimeoutMinutes());
        consumer.subscribe(props.getTopic(), "*");
        consumer.registerMessageListener((MessageListenerConcurrently) (msgs, context) -> {
            boolean hasFail = false;
            for (MessageExt message : msgs) {
                try {
                    TaskMessage msg = objectMapper.readValue(message.getBody(), TaskMessage.class);
                    log.info("[MQ] consume taskId={} route={} reconsumeTimes={}",
                            msg.taskId(), msg.route(), message.getReconsumeTimes());
                    executor.execute(msg);
                } catch (Exception e) {
                    hasFail = true;
                    long times = message.getReconsumeTimes();
                    log.error("[MQ] consume fail msgId={} reconsumeTimes={} err={}",
                            message.getMsgId(), times, e.getMessage());
                    if (times >= props.getMaxReconsumeTimes()) {
                        deadLetterFallback(message);
                    }
                }
            }
            return hasFail ? ConsumeConcurrentlyStatus.RECONSUME_LATER : ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
        });
        consumer.start();
        log.info("[MQ] consumer started namesrv={} topic={} group={} threads={}-{} acl={}",
                props.getNameServer(), props.getTopic(), props.getConsumerGroup(),
                props.getConsumerMinThreads(), props.getConsumerMaxThreads(),
                !props.getAccessKey().isBlank());
    }

    /** 死信兜底：超过最大重试次数，记录告警并把任务标记 FAILED，避免状态悬挂 */
    private void deadLetterFallback(MessageExt message) {
        String taskId = message.getUserProperty("taskId");
        log.error("[MQ] DEAD-LETTER msgId={} taskId={} 超过最大重试 {} 次，兜底标记 FAILED",
                message.getMsgId(), taskId, props.getMaxReconsumeTimes());
        if (taskId == null || taskId.isBlank()) {
            return;
        }
        TaskDTO task = taskService.get(taskId);
        if (task != null && !"DONE".equals(task.getStatus()) && !"FAILED".equals(task.getStatus())) {
            taskService.update(taskId, "FAILED", "MQ 消费多次失败进入死信", null);
        }
    }

    public void shutdown() {
        if (consumer != null) {
            consumer.shutdown();
        }
    }

    private RPCHook aclHook() {
        if (props.getAccessKey() == null || props.getAccessKey().isBlank()) {
            return null;
        }
        return new AclClientRPCHook(new SessionCredentials(props.getAccessKey(), props.getSecretKey()));
    }
}
