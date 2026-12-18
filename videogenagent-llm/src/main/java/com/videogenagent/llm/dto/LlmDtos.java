package com.videogenagent.llm.dto;

import lombok.Data;

import java.util.List;

/**
 * 模型服务结构化输出 DTO
 */
public class LlmDtos {

    @Data
    public static class EpisodePlan {
        private String title;
        /** 开场钩子 */
        private String hook;
        /** 核心冲突 */
        private String conflict;
        /** 结尾悬念 */
        private String cliffhanger;
        /** 剧情反转 */
        private String reversal;
    }

    @Data
    public static class DecomposeResult {
        private List<EpisodePlan> episodes;
    }

    @Data
    public static class AppearancePlan {
        private String front;
        private String side;
        private String body;
        /** 背面外貌 */
        private String back;
        /** 服饰造型 */
        private String outfit;
        /** 配色方案 */
        private String color;
    }

    @Data
    public static class CharacterDesign {
        private String name;
        private String profile;
        private AppearancePlan appearance;
    }

    @Data
    public static class StoryboardPlan {
        private Integer episodeNo;
        private Integer seq;
        /** 场景 */
        private String scene;
        /** 出场角色 */
        private String role;
        private String prompt;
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
    }
}
