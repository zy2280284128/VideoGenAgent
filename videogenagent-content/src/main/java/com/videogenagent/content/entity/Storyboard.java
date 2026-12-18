package com.videogenagent.content.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("storyboard")
public class Storyboard {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long projectId;

    private Integer episodeNo;

    private Integer seq;

    /** 场景 */
    private String scene;

    /** 出场角色 */
    private String role;

    /** 画面出图提示词 */
    private String prompt;

    /** 动作表情 */
    private String action;

    private String emotion;

    private String prop;

    /** 台词 */
    private String dialogue;

    /** 音效 */
    private String sound;

    /** 景别：全景 / 中景 / 近景 / 特写 */
    private String shotType;

    /** 时长，如 3s */
    private String duration;

    private String imageUrl;

    private String videoUrl;

    /** PENDING / IMAGED / VIDEOD */
    private String status;

    private LocalDateTime createdAt;
}
