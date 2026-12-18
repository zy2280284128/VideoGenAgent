package com.videogenagent.content.service;

import com.videogenagent.content.config.MongoProperties;
import com.videogenagent.content.doc.Draft;
import com.videogenagent.content.doc.DraftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 草稿 / 中间产物存取服务（MongoDB）。
 * 承载 schema 松散的 AI 原始返回、版本化草稿；强结构业务数据仍走 MySQL。
 */
@Service
@RequiredArgsConstructor
public class DraftService {

    private final DraftRepository repository;
    private final MongoProperties props;

    /** 保存一条草稿（新增；带 id 时按 id 覆盖） */
    public Draft save(String projectId, String taskId, String bizType, Object payload) {
        Draft draft = new Draft();
        draft.setProjectId(projectId);
        draft.setTaskId(taskId);
        draft.setBizType(bizType);
        draft.setPayload(payload);
        LocalDateTime now = LocalDateTime.now();
        draft.setCreatedAt(now);
        draft.setUpdatedAt(now);
        return repository.save(draft);
    }

    /** 按任务查询草稿 */
    public Optional<Draft> byTask(String taskId) {
        return repository.findByTaskId(taskId);
    }

    /** 按项目倒序查询草稿 */
    public List<Draft> byProject(String projectId) {
        return repository.findByProjectIdOrderByCreatedAtDesc(projectId);
    }

    public boolean enabled() {
        return props.isEnabled();
    }
}
