# FastAPI RAG 对照服务（Python 栈）

> 定位：与 Java 主服务（`videogenagent-rag`）形成**对照实现**，覆盖岗 B 关键词：
> FastAPI / Chroma / FAISS / Pandas / 混合检索 / 重排。本机只保留代码，依赖按需装到独立虚拟环境，不占用系统盘。

## 目录结构

```
python/rag-service/
├── app/
│   ├── main.py        # FastAPI 入口：入库 / 检索 / 清洗
│   ├── config.py      # 环境变量配置（向量后端、模型、阈值、条数）
│   ├── embedder.py    # 向量化适配：Ollama / OpenAI 兼容
│   ├── retriever.py   # 向量库抽象：Chroma / FAISS 切换 + 关键词混合召回
│   ├── reranker.py    # 合并去重 + 余弦重排（预留 cross-encoder）
│   ├── clean.py       # Pandas 去空 / 去重 / 空白规范化
│   └── schemas.py     # Pydantic 请求 / 响应模型
├── scripts/
│   └── build_index.py # 离线建库脚本
└── requirements.txt
```

## 安装（独立虚拟环境，建议放 D 盘）

```powershell
# 在 D:\Program Files 或项目内建虚拟环境，避免污染系统盘
python -m venv D:\Program Files\venv\rag-service
D:\Program Files\venv\rag-service\Scripts\Activate.ps1

cd D:\workplace\videogenagent\python\rag-service
pip install -r requirements.txt
```

## 启动

```powershell
# 选择向量后端：chroma | faiss（默认 chroma）
$env:VECTOR_BACKEND="chroma"
uvicorn app.main:app --host 0.0.0.0 --port 8200
```

健康检查：`GET http://127.0.0.1:8200/health`

## 接口示例

### 1. 入库

```http
POST /rag/index
[
  {"id": "doc-001", "content": "橘色小浣熊性格外向好胜，清晨在竹林小院醒来。", "metadata": {"bizType": "character"}}
]
```

### 2. 混合检索 + 重排

```http
POST /rag/search
{ "query": "浣熊为什么去擂台", "top_k": 5, "rerank_top_k": 3 }
```

响应：

```json
{
  "query": "浣熊为什么去擂台",
  "backend": "chroma",
  "hit_count": 2,
  "results": [
    {"id": "doc-001", "content": "…", "score": 0.71, "metadata": {"bizType": "character"}}
  ]
}
```

### 3. 文本清洗（入库前管线）

```http
POST /rag/clean
{ "texts": ["  重复文本 ", "重复文本", "", "  新的剧情台词  "] }
```

## 环境变量

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `VECTOR_BACKEND` | `chroma` | `chroma` / `faiss` |
| `EMBED_PROVIDER` | `ollama` | `ollama` / `openai` |
| `EMBED_MODEL` | `bge-m3` | 向量化模型（1024 维） |
| `OLLAMA_BASE_URL` | `http://192.168.0.50:11434` | 内网 Ollama 地址 |
| `RAG_TOP_K` | `5` | 向量召回条数（重排前） |
| `RAG_RERANK_TOP_K` | `3` | 重排后保留条数 |
| `RAG_SCORE_THRESHOLD` | `0.3` | 相似度阈值 |
| `FAISS_INDEX_DIR` | `./storage/faiss` | FAISS 索引持久化目录 |

## 与 Java 主服务对照

| 能力 | Java 主服务 | 本 Python 对照服务 |
| --- | --- | --- |
| 接口框架 | Spring Boot REST | FastAPI |
| 向量库 | Milvus / pgvector 抽象 | Chroma / FAISS 切换 |
| 向量化 | Ollama `/api/embed` | Ollama `/api/embed`（同口径） |
| 检索 | 混合检索 + 轻量重排 | 向量召回 + 关键词召回 + 余弦重排 |
| 清洗 | 落库前规范化 | Pandas 清洗管线 |
| 部署位置 | 中间件集中在 .50 | 对照演示，独立进程 |

> 本服务不接入 Java 主链路；需要演示 Python 栈 RAG 时独立启动即可。
