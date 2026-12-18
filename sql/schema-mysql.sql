-- ============================================================
-- video_agent 业务库（MySQL 9.x）
-- 字符集 utf8mb4；表结构与 content 服务实体对齐
-- ============================================================

CREATE DATABASE IF NOT EXISTS video_agent
    DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;

USE video_agent;

-- 项目
CREATE TABLE IF NOT EXISTS project (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    title            VARCHAR(128),
    synopsis         TEXT,
    status           VARCHAR(32),
    episode_count    INT DEFAULT 1,
    episode_duration INT DEFAULT 10,
    created_at       DATETIME,
    updated_at       DATETIME
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 剧集解构剧本
CREATE TABLE IF NOT EXISTS script (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id   BIGINT,
    episodes_json TEXT,
    status       VARCHAR(32),
    created_at   DATETIME,
    INDEX idx_project (project_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 角色三视图（注意：character 是 MySQL 保留字，故表名用 character_profile）
CREATE TABLE IF NOT EXISTS character_profile (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id      BIGINT,
    name            VARCHAR(64),
    profile         TEXT,
    appearance_json TEXT,
    consistency_ref VARCHAR(255),
    created_at      DATETIME,
    INDEX idx_project (project_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 分镜
CREATE TABLE IF NOT EXISTS storyboard (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id BIGINT,
    episode_no INT,
    seq        INT,
    scene      VARCHAR(255),
    role       VARCHAR(128),
    prompt     TEXT,
    action     TEXT,
    emotion    VARCHAR(64),
    prop       VARCHAR(128),
    dialogue   TEXT,
    sound      VARCHAR(255),
    shot_type  VARCHAR(32),
    duration   VARCHAR(16),
    image_url  VARCHAR(255),
    video_url  VARCHAR(255),
    status     VARCHAR(32),
    created_at DATETIME,
    INDEX idx_project (project_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
