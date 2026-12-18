# -*- coding: utf-8 -*-
"""在 video_agent_vector 库启用 pgvector 扩展（幂等）。统一连接层见 db.py。"""
import db

PG_DB = "video_agent_vector"

db.execute("CREATE EXTENSION IF NOT EXISTS vector", kind="pg", database=PG_DB)
row = db.query_one(
    "SELECT extname, extversion FROM pg_extension WHERE extname='vector'",
    kind="pg", database=PG_DB,
)
print("pgvector 已启用:", row)
db.dispose_all()
