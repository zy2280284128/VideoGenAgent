package com.videogenagent.content.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("project")
public class Project {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    private String synopsis;

    /** DRAFT / DECOMPOSED / STORYBOARDED / RENDERED */
    private String status;

    /** 设定集数 */
    private Integer episodeCount;

    /** 每集时长（秒） */
    private Integer episodeDuration;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
