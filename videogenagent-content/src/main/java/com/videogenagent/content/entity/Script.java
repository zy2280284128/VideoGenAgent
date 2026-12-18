package com.videogenagent.content.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("script")
public class Script {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long projectId;

    /** 剧集解构结果 JSON：[{title, hook, conflict}] */
    private String episodesJson;

    private String status;

    private LocalDateTime createdAt;
}
