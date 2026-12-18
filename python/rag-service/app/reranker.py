"""轻量重排：向量召回 + 关键词召回合并去重，按相似度重排；预留 cross-encoder 接口。"""
from __future__ import annotations

from typing import Any, Dict, List, Optional

import numpy as np


def _cosine(a: List[float], b: List[float]) -> float:
    va, vb = np.asarray(a), np.asarray(b)
    denom = np.linalg.norm(va) * np.linalg.norm(vb) + 1e-8
    return float(va @ vb / denom)


def merge_rerank(query_embedding: List[float],
                 vector_hits: List[Dict[str, Any]],
                 keyword_hits: List[Dict[str, Any]],
                 doc_embeddings: Optional[Dict[str, List[float]]],
                 top_k: int,
                 score_threshold: float) -> List[Dict[str, Any]]:
    """合并两路召回，按余弦相似度（有文档向量时）+ 召回分加权重排。"""
    merged: Dict[str, Dict[str, Any]] = {}
    for hit in vector_hits + keyword_hits:
        merged.setdefault(hit["id"], hit)

    scored: List[Dict[str, Any]] = []
    for hit in merged.values():
        score = hit.get("score", 0.0)
        if doc_embeddings and hit["id"] in doc_embeddings:
            cos = _cosine(query_embedding, doc_embeddings[hit["id"]])
            score = 0.5 * score + 0.5 * cos
        if score >= score_threshold:
            scored.append({**hit, "score": round(score, 4)})

    scored.sort(key=lambda h: h["score"], reverse=True)
    return scored[:top_k]
