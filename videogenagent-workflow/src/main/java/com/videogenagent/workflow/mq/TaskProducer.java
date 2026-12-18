package com.videogenagent.workflow.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.videogenagent.workflow.config.MqProperties;
import com.videogenagent.workflow.dispatch.TaskMessage;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.acl.common.AclClientRPCHook;
import org.apache.rocketmq.acl.common.SessionCredentials;
import org.apache.rocketmq.client.exception.MQClientException;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.common.message.Message;
import org.apache.rocketmq.remoting.RPCHook;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * RocketMQ 生产者（原生客户端，条件装配）。
 *
 * <p>仅当 {@code videogenagent.mq.enabled=true} 时启动；消息体为 Jackson 序列化的
 * {@link TaskMessage}，tag 取路由（agent / pipeline）。Broker 开启 ACL 时，
 * 通过 {@link AclClientRPCHook} 注入 accessKey/secretKey。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "videogenagent.mq.enabled", havingValue = "true")
public class TaskProducer {

    private final MqProperties props;
    private final ObjectMapper objectMapper;
    private DefaultMQProducer producer;

    @PostConstruct
    public void init() throws MQClientException {
        producer = new DefaultMQProducer(props.getProducerGroup(), aclHook());
        producer.setNamesrvAddr(props.getNameServer());
        producer.start();
        log.info("[MQ] producer started namesrv={} topic={} acl={}",
                props.getNameServer(), props.getTopic(), !props.getAccessKey().isBlank());
    }

    /** 同步发送任务消息；发送失败抛异常由上层兜底。 */
    public void send(TaskMessage message) throws Exception {
        byte[] body = objectMapper.writeValueAsBytes(message);
        Message msg = new Message(props.getTopic(), message.route(), body);
        msg.putUserProperty("taskId", message.taskId());
        msg.putUserProperty("traceId", message.traceId() == null ? "" : message.traceId());
        var result = producer.send(msg);
        log.info("[MQ] send ok taskId={} route={} sendStatus={} msgId={} reconsumeTimes=0",
                message.taskId(), message.route(), result.getSendStatus(), result.getMsgId());
    }

    public void shutdown() {
        if (producer != null) {
            producer.shutdown();
        }
    }

    private RPCHook aclHook() {
        if (props.getAccessKey() == null || props.getAccessKey().isBlank()) {
            return null;
        }
        return new AclClientRPCHook(new SessionCredentials(props.getAccessKey(), props.getSecretKey()));
    }
}
