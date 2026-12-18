-- ============================================================
-- video_agent_vector 向量库（PostgreSQL 19 + pgvector）
-- 知识库表 kb_doc 由 rag 服务启动时自动创建（幂等），此处仅建库。
-- 前置：pgvector 扩展已安装（install.ps1 -WithPgVector）。
-- ============================================================

CREATE DATABASE video_agent_vector ENCODING 'UTF8';

-- 连接到 video_agent_vector 后，可手动校验扩展：
-- CREATE EXTENSION IF NOT EXISTS vector;
-- SELECT extname, extversion FROM pg_extension WHERE extname = 'vector';
