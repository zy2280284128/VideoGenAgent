"""向量化适配层：Ollama / OpenAI 兼容端点，与 Java 主服务的 embed 口径对齐。"""
from __future__ import annotations

import os
from typing import List

import httpx

from .config import settings


class Embedder:
    def embed(self, texts: List[str]) -> List[List[float]]:
        raise NotImplementedError


class OllamaEmbedder(Embedder):
    """内网 Ollama /api/embed，bge-m3 输出 1024 维。"""

    def embed(self, texts: List[str]) -> List[List[float]]:
        resp = httpx.post(
            f"{settings.ollama_base_url}/api/embed",
            json={"model": settings.embed_model, "input": texts},
            timeout=60,
        )
        resp.raise_for_status()
        return resp.json().get("embeddings", [])


class OpenAiEmbedder(Embedder):
    """OpenAI 兼容 /v1/embeddings；apiKey 走环境变量，不写死。"""

    def embed(self, texts: List[str]) -> List[List[float]]:
        api_key = os.environ.get("OPENAI_API_KEY", "")
        base_url = os.environ.get("OPENAI_BASE_URL", "https://api.openai.com")
        resp = httpx.post(
            f"{base_url}/v1/embeddings",
            headers={"Authorization": f"Bearer {api_key}"},
            json={"model": settings.embed_model, "input": texts},
            timeout=60,
        )
        resp.raise_for_status()
        return [item["embedding"] for item in resp.json().get("data", [])]


def get_embedder() -> Embedder:
    if settings.embed_provider == "openai":
        return OpenAiEmbedder()
    return OllamaEmbedder()
