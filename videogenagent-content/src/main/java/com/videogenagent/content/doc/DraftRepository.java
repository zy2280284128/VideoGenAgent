package com.videogenagent.content.doc;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

/**
 * 草稿仓储（Spring Data MongoDB）。
 * 派生查询方法名约定：projectId+createdAt 倒序、taskId 精确查询。
 */
public interface DraftRepository extends MongoRepository<Draft, String> {

    /** 按项目倒序查询草稿 */
    List<Draft> findByProjectIdOrderByCreatedAtDesc(String projectId);

    /** 按任务查询草稿 */
    Optional<Draft> findByTaskId(String taskId);
}
