package com.videogenagent.rag.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 启动时初始化 pgvector 扩展与知识库表（幂等）。
 * 前提：PostgreSQL 已安装 pgvector 扩展。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RagSchemaInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        jdbcTemplate.execute("CREATE EXTENSION IF NOT EXISTS vector");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS kb_doc (
                    id BIGSERIAL PRIMARY KEY,
                    biz_type VARCHAR(32),
                    ref_id VARCHAR(64),
                    title VARCHAR(255),
                    content TEXT,
                    chunk_index INT DEFAULT 0,
                    embedding vector(1024),
                    created_at TIMESTAMP DEFAULT NOW()
                )""");
        // 老库补列（幂等）
        jdbcTemplate.execute("ALTER TABLE kb_doc ADD COLUMN IF NOT EXISTS chunk_index INT DEFAULT 0");
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS kb_doc_embedding_idx
                ON kb_doc USING hnsw (embedding vector_cosine_ops)""");
        log.info("pgvector 知识库表 kb_doc 已就绪");
    }
}
