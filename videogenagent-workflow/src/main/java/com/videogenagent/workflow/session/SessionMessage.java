package com.videogenagent.workflow.session;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 会话历史消息（多轮对话短期记忆，持久化到 Redis 会话列表）。
 * 普通 JavaBean 以便 JSON 序列化 / 反序列化可靠读写。
 *
 * @param role    角色：system / user / assistant
 * @param content 消息内容
 * @param taskId  关联任务 ID（可空）
 * @param ts      时间戳（毫秒）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SessionMessage {

    private String role;
    private String content;
    private String taskId;
    private long ts;

    public static SessionMessage of(String role, String content, String taskId) {
        return new SessionMessage(role, content, taskId, System.currentTimeMillis());
    }
}
