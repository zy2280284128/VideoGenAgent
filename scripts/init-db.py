# -*- coding: utf-8 -*-
"""
初始化 video_agent 数据库：
  - MySQL：建库 video_agent + 四张业务表
  - PostgreSQL：建库 video_agent_vector（kb_doc 表由 rag 服务启动时自动创建）
幂等可重复执行。统一连接层见 db.py。
"""
import sys
from pathlib import Path

from sqlalchemy import text

import db

ROOT = Path(__file__).resolve().parent.parent
MYSQL_DB = "video_agent"
PG_DB = "video_agent_vector"


def split_statements(sql: str):
    statements = []
    buf = []
    for line in sql.splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("--"):
            continue
        buf.append(line)
        if stripped.endswith(";"):
            statements.append("\n".join(buf).rstrip(";").strip())
            buf = []
    if buf:
        statements.append("\n".join(buf).strip())
    return [s for s in statements if s]


def init_mysql():
    print(f"[MySQL] 连接 {db.CONF['host']}:{db.CONF['mysql_port']}")
    db.create_database(MYSQL_DB, "mysql")
    sql_path = ROOT / "sql" / "schema-mysql.sql"
    with sql_path.open(encoding="utf-8") as f:
        sql = f.read()
    engine = db.get_engine("mysql", MYSQL_DB)
    with engine.begin() as conn:
        for stmt in split_statements(sql):
            if stmt.upper().startswith("CREATE DATABASE") or stmt.upper().startswith("USE"):
                continue
            conn.execute(text(stmt))
    print(f"[MySQL] {MYSQL_DB} 库表初始化完成")


def init_pg():
    print(f"[PostgreSQL] 连接 {db.CONF['host']}:{db.CONF['pg_port']}")
    exists = db.query_one(
        "SELECT 1 FROM pg_database WHERE datname=:n", {"n": PG_DB}, kind="pg"
    )
    if not exists:
        db.create_database(PG_DB, "pg")
        print(f"[PostgreSQL] 已建库 {PG_DB}")
    else:
        print(f"[PostgreSQL] {PG_DB} 已存在，跳过")

    row = db.query_one(
        "SELECT extname, extversion FROM pg_extension WHERE extname='vector'",
        kind="pg", database=PG_DB,
    )
    if row:
        print(f"[PostgreSQL] pgvector 已安装: {row['extversion']}")
    else:
        print("[PostgreSQL] 警告: 未检测到 pgvector 扩展，rag 服务启动建表会失败，需先安装 pgvector")


if __name__ == "__main__":
    try:
        init_mysql()
        init_pg()
        db.dispose_all()
        print("\n数据库初始化完成。")
    except Exception as e:
        print("初始化失败:", e)
        sys.exit(1)
