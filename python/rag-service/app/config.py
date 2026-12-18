"""服务配置：全部走环境变量，默认值指向内网 .50 中间件。"""
from __future__ import annotations

import os
from dataclasses import dataclass


def _env(name: str, default: str) -> str:
    return os.environ.get(name, default)


@dataclass
class Settings:
    # 向量后端：chroma | faiss
    vector_backend: str = _env("VECTOR_BACKEND", "chroma")
    # 向量化提供方：ollama | openai
    embed_provider: str = _env("EMBED_PROVIDER", "ollama")
    embed_model: str = _env("EMBED_MODEL", "bge-m3")
    ollama_base_url: str = _env("OLLAMA_BASE_URL", "http://192.168.0.50:11434")
    # 向量召回条数（重排前）
    top_k: int = int(_env("RAG_TOP_K", "5"))
    # 重排后保留条数
    rerank_top_k: int = int(_env("RAG_RERANK_TOP_K", "3"))
    # 检索相似度阈值，低于该值不返回
    score_threshold: float = float(_env("RAG_SCORE_THRESHOLD", "0.3"))
    # FAISS 索引持久化目录
    faiss_index_dir: str = _env("FAISS_INDEX_DIR", "./storage/faiss")


settings = Settings()
