package com.videogenagent.content.doc;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * 草稿 / 中间产物文档（MongoDB）。
 *
 * <p>与 MySQL 强结构业务数据区分：本类承载 schema 松散、字段易变的 AI 原始返回、
 * 版本化草稿、模板锚点等。
 */
@Data
@Document(collection = "drafts")
public class Draft {

    /** 文档 ID（Mongo ObjectId 字符串） */
    @Id
    private String id;

    /** 关联项目 ID */
    private String projectId;

    /** 关联任务 ID */
    private String taskId;

    /** 业务类型：script / character / storyboard / template */
    private String bizType;

    /** 非结构化 JSON 载荷 */
    private Object payload;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
