package com.videogenagent.workflow.session;

import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 会话记忆服务：多轮对话历史持久化到 Redis 会话列表。
 *
 * <p>记忆分层：
 * <ul>
 *   <li>会话短期记忆：本服务按 sessionId 保存最近若干轮消息，供多轮上下文拼接；</li>
 *   <li>长期记忆：角色人设 / 语料经 RAG 入库，跨任务按相似度召回（已有）。</li>
 * </ul>
 * 会话键带 TTL 自动过期；列表超 {@code MAX_MESSAGES} 条裁剪，避免长期膨胀。
 */
@Service
@RequiredArgsConstructor
public class SessionMemoryService {

    private static final String KEY_PREFIX = "wf:session:";
    private static final String KEY_SUFFIX = ":messages";
    private static final Duration TTL = Duration.ofDays(7);
    private static final int MAX_MESSAGES = 50;

    private final StringRedisTemplate redisTemplate;

    /** 追加一条会话消息，并裁剪到最近 MAX_MESSAGES 条 */
    public void append(String sessionId, String role, String content, String taskId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        String key = key(sessionId);
        SessionMessage message = SessionMessage.of(role, content, taskId);
        redisTemplate.opsForList().rightPush(key, JSONUtil.toJsonStr(message));
        redisTemplate.opsForList().trim(key, -MAX_MESSAGES, -1);
        redisTemplate.expire(key, TTL);
    }

    /** 读取会话全部历史消息（按时间顺序） */
    public List<SessionMessage> list(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return List.of();
        }
        List<String> raw = redisTemplate.opsForList().range(key(sessionId), 0, -1);
        List<SessionMessage> out = new ArrayList<>();
        if (raw != null) {
            for (String item : raw) {
                try {
                    out.add(JSONUtil.toBean(item, SessionMessage.class));
                } catch (Exception ignored) {
                    // 单条脏数据跳过，不拖累整段历史
                }
            }
        }
        return out;
    }

    /** 拼接会话历史为上下文文本（每条截断，供模型上下文注入） */
    public String historyText(String sessionId) {
        List<SessionMessage> messages = list(sessionId);
        if (messages.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (SessionMessage m : messages) {
            String text = m.getContent() == null ? "" : m.getContent();
            if (text.length() > 200) {
                text = text.substring(0, 200) + "…";
            }
            sb.append(m.getRole()).append(": ").append(text).append("\n");
        }
        return sb.toString().strip();
    }

    private String key(String sessionId) {
        return KEY_PREFIX + sessionId + KEY_SUFFIX;
    }
}
