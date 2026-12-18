# -*- coding: utf-8 -*-
"""探测 PG 中 vector 扩展是否可用/已安装，并打印 PG 版本。统一连接层见 db.py。"""
import db

PG_DB = "video_agent_vector"

row = db.query_one(
    "SELECT name, default_version, installed_version FROM pg_available_extensions WHERE name='vector'",
    kind="pg", database=PG_DB,
)
print("vector available:", row)
print("version:", db.scalar("SELECT version()", kind="pg", database=PG_DB))
db.dispose_all()
