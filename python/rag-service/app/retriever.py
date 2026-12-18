"""向量检索抽象：Chroma / FAISS 双后端可切换，向量召回 + 关键词混合召回。"""
from __future__ import annotations

import json
import os
from pathlib import Path
from typing import Any, Dict, List, Optional

import numpy as np

from .config import settings


class VectorStore:
    """向量库统一接口：写入、按向量召回。"""

    def add(self, ids: List[str], documents: List[str],
            embeddings: List[List[float]], metadatas: List[Dict[str, Any]]) -> None:
        raise NotImplementedError

    def search(self, query_embedding: List[float], k: int) -> List[Dict[str, Any]]:
        raise NotImplementedError


class ChromaStore(VectorStore):
    """Chroma 持久化集合。"""

    def __init__(self, collection_name: str = "video_agent"):
        import chromadb

        self.client = chromadb.PersistentClient(path="./storage/chroma")
        self.collection = self.client.get_or_create_collection(collection_name)

    def add(self, ids, documents, embeddings, metadatas) -> None:
        self.collection.upsert(ids=ids, documents=documents,
                                 embeddings=embeddings, metadatas=metadatas)

    def search(self, query_embedding, k) -> List[Dict[str, Any]]:
        res = self.collection.query(query_embeddings=[query_embedding], n_results=k)
        hits: List[Dict[str, Any]] = []
        ids = res.get("ids", [[]])[0]
        docs = res.get("documents", [[]])[0]
        metas = res.get("metadatas", [[]])[0]
        dists = res.get("distances", [[]])[0]
        for i, _id in enumerate(ids):
            # L2 距离转相似度（越大越相似）
            score = 1.0 / (1.0 + float(dists[i])) if i < len(dists) else 0.0
            hits.append({"id": _id, "content": docs[i], "score": score,
                         "metadata": metas[i] if i < len(metas) else {}})
        return hits


class FaissStore(VectorStore):
    """FAISS 内存索引，可持久化到目录；元数据落 JSON。"""

    def __init__(self, index_dir: Optional[str] = None):
        import faiss

        self.faiss = faiss
        self.index_dir = Path(index_dir or settings.faiss_index_dir)
        self.index_dir.mkdir(parents=True, exist_ok=True)
        self._ids: List[str] = []
        self._documents: List[str] = []
        self._metadatas: List[Dict[str, Any]] = []
        self._index: Optional[Any] = None
        self._load()

    def add(self, ids, documents, embeddings, metadatas) -> None:
        vecs = np.asarray(embeddings, dtype=np.float32)
        if self._index is None:
            self._index = self.faiss.IndexFlatL2(vecs.shape[1])
        self._index.add(vecs)
        self._ids.extend(ids)
        self._documents.extend(documents)
        self._metadatas.extend(metadatas)
        self._persist()

    def search(self, query_embedding, k) -> List[Dict[str, Any]]:
        if self._index is None:
            return []
        q = np.asarray([query_embedding], dtype=np.float32)
        dists, idxs = self._index.search(q, min(k, self._index.ntotal))
        hits: List[Dict[str, Any]] = []
        for i, idx in enumerate(idxs[0]):
            if idx < 0:
                continue
            score = 1.0 / (1.0 + float(dists[0][i]))
            hits.append({"id": self._ids[idx], "content": self._documents[idx],
                         "score": score, "metadata": self._metadatas[idx]})
        return hits

    def _persist(self) -> None:
        self.faiss.write_index(self._index, str(self.index_dir / "index.faiss"))
        (self.index_dir / "meta.json").write_text(
            json.dumps({"ids": self._ids, "documents": self._documents,
                        "metadatas": self._metadatas}, ensure_ascii=False),
            encoding="utf-8")

    def _load(self) -> None:
        meta_file = self.index_dir / "meta.json"
        index_file = self.index_dir / "index.faiss"
        if not meta_file.exists() or not index_file.exists():
            return
        meta = json.loads(meta_file.read_text(encoding="utf-8"))
        self._ids = meta["ids"]
        self._documents = meta["documents"]
        self._metadatas = meta["metadatas"]
        self._index = self.faiss.read_index(str(index_file))


def get_vector_store() -> VectorStore:
    if settings.vector_backend == "faiss":
        return FaissStore()
    return ChromaStore()


def keyword_recall(query: str, documents: List[str], ids: List[str],
                   metadatas: List[Dict[str, Any]], k: int) -> List[Dict[str, Any]]:
    """轻量关键词召回（混合检索补充）：命中关键词即给出基础分。
    生产可替换为 BM25；这里保持零依赖、可离线演示。"""
    terms = [t for t in query.replace("，", " ").replace("。", " ").split() if t]
    hits: List[Dict[str, Any]] = []
    for i, doc in enumerate(documents):
        if not terms:
            break
        hit = sum(1 for t in terms if t in doc)
        if hit > 0:
            hits.append({"id": ids[i], "content": doc,
                         "score": 0.2 + 0.1 * hit, "metadata": metadatas[i]})
    hits.sort(key=lambda h: h["score"], reverse=True)
    return hits[:k]
