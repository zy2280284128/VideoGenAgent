package com.videogenagent.content.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("character_profile")
public class Character {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long projectId;

    private String name;

    /** 人物小传 */
    private String profile;

    /** 三视图外貌 JSON：{front, side, body} */
    private String appearanceJson;

    /** 一致性参考图 URL（出图后回写） */
    private String consistencyRef;

    private LocalDateTime createdAt;
}
