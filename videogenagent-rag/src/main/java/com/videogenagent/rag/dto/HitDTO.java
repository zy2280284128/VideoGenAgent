package com.videogenagent.rag.dto;

import lombok.Data;

@Data
public class HitDTO {
    private String refId;
    private String title;
    private String content;
    private Double score;
    /** 该片段在原文中的序号（从 0 开始） */
    private Integer chunkIndex;
}
