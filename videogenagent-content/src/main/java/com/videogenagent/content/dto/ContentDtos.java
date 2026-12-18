package com.videogenagent.content.dto;

import lombok.Data;

import java.util.List;

/**
 * 内容服务共享 DTO 聚合
 */
public class ContentDtos {

    @Data
    public static class ProjectDTO {
        private Long id;
        private String title;
        private String synopsis;
        private String status;
        private Integer episodeCount;
        private Integer episodeDuration;
    }

    @Data
    public static class ProjectListItemDTO {
        private Long id;
        private String title;
        private String synopsis;
        private String status;
        private Integer episodeCount;
        private Integer episodeDuration;
        private String createdAt;
        private Integer characterCount;
        private Integer storyboardCount;
    }

    @Data
    public static class EpisodeDTO {
        private String title;
        private String hook;
        private String conflict;
        private String cliffhanger;
        private String reversal;
    }

    @Data
    public static class ScriptDTO {
        private List<EpisodeDTO> episodes;
    }

    @Data
    public static class AppearanceDTO {
        private String front;
        private String side;
        private String body;
        private String back;
        private String outfit;
        private String color;
    }

    @Data
    public static class CharacterDTO {
        private Long id;
        private String name;
        private String profile;
        private AppearanceDTO appearance;
        private String consistencyRef;
    }

    @Data
    public static class StoryboardDTO {
        private Long id;
        private Integer episodeNo;
        private Integer seq;
        private String scene;
        private String role;
        private String prompt;
        private String action;
        private String emotion;
        private String prop;
        private String dialogue;
        private String sound;
        private String shotType;
        private String duration;
        private String imageUrl;
        private String videoUrl;
        private String status;
    }

    @Data
    public static class AggregateDTO {
        private ProjectDTO project;
        private ScriptDTO script;
        private List<CharacterDTO> characters;
        private List<StoryboardDTO> storyboards;
    }
}
