"""FastAPI 入口：RAG 入库 / 检索 / 文本清洗，与 Java 主服务形成对照实现。"""
from __future__ import annotations

from fastapi import FastAPI

from .clean import clean_texts
from .config import settings
from .embedder import get_embedder
from .reranker import merge_rerank
from .retriever import get_vector_store
from .schemas import (
    CleanRequest,
    CleanResponse,
    DocumentIn,
    Hit,
    SearchRequest,
    SearchResponse,
)

app = FastAPI(title="VideoGenAgent RAG 对照服务", version="1.0.0")

embedder = get_embedder()
store = get_vector_store()


@app.get("/health")
def health() -> dict:
    return {"status": "up", "backend": settings.vector_backend, "embed_model": settings.embed_model}


@app.post("/rag/index")
def index(docs: list[DocumentIn]) -> dict:
    texts = [d.content for d in docs]
    embeddings = embedder.embed(texts)
    store.add([d.id for d in docs], texts, embeddings, [d.metadata for d in docs])
    return {"indexed": len(docs)}


@app.post("/rag/search", response_model=SearchResponse)
def search(req: SearchRequest) -> SearchResponse:
    top_k = req.top_k or settings.top_k
    rerank_top = req.rerank_top_k or settings.rerank_top_k
    query_embedding = embedder.embed([req.query])[0]
    vector_hits = store.search(query_embedding, top_k)
    hits = merge_rerank(query_embedding, vector_hits, [], None,
                         rerank_top, settings.score_threshold)
    return SearchResponse(
        query=req.query,
        backend=settings.vector_backend,
        hit_count=len(hits),
        results=[Hit(**h) for h in hits],
    )


@app.post("/rag/clean", response_model=CleanResponse)
def clean(req: CleanRequest) -> CleanResponse:
    cleaned, removed = clean_texts(req.texts)
    return CleanResponse(cleaned=cleaned, removed=removed)
