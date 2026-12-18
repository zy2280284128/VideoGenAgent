"""离线建库脚本：样例语料 → 清洗 → 向量化 → 入库。

用法（在 rag-service 目录下）：
    python -m scripts.build_index
"""
from __future__ import annotations

from app.clean import clean_texts
from app.embedder import get_embedder
from app.retriever import get_vector_store

SAMPLES = [
    {"id": "doc-001", "content": "橘色小浣熊性格外向好胜，清晨在竹林小院醒来，决定去参加擂台比武。",
     "metadata": {"bizType": "character"}},
    {"id": "doc-002", "content": "松鼠同样好胜，半路与浣熊对峙，两人从较劲到结伴参加比武。",
     "metadata": {"bizType": "plot"}},
]


def main() -> None:
    texts = [s["content"] for s in SAMPLES]
    cleaned, removed = clean_texts(texts)
    embedder = get_embedder()
    store = get_vector_store()
    embeddings = embedder.embed(cleaned)
    store.add([s["id"] for s in SAMPLES[:len(cleaned)]], cleaned, embeddings,
              [s["metadata"] for s in SAMPLES[:len(cleaned)]])
    print(f"indexed={len(cleaned)} removed={removed} backend={store.__class__.__name__}")


if __name__ == "__main__":
    main()
