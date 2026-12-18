"""Pydantic 请求 / 响应模型。"""
from __future__ import annotations

from typing import Any, Dict, List, Optional

from pydantic import BaseModel, Field


class DocumentIn(BaseModel):
    id: str
    content: str
    metadata: Dict[str, Any] = Field(default_factory=dict)


class SearchRequest(BaseModel):
    query: str
    top_k: Optional[int] = None
    rerank_top_k: Optional[int] = None


class Hit(BaseModel):
    id: str
    content: str
    score: float
    metadata: Dict[str, Any] = Field(default_factory=dict)


class SearchResponse(BaseModel):
    query: str
    backend: str
    hit_count: int
    results: List[Hit]


class CleanRequest(BaseModel):
    texts: List[str]


class CleanResponse(BaseModel):
    cleaned: List[str]
    removed: int
