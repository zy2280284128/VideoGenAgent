# -*- coding: utf-8 -*-
"""
db.py —— MySQL / PostgreSQL 统一连接层
基于 SQLAlchemy 2.x + PyMySQL + psycopg3，带连接池、自动重连、事务封装。

数据库地址、账号、密码均由环境变量注入，不在脚本写死：
    MySQL：MYSQL_USER / MYSQL_PASSWORD / MYSQL_PORT / MYSQL_DB（host 用 DB_HOST）
    PG   ：PG_USER / PG_PASSWORD / PG_PORT / PG_DB（host 用 DB_HOST）
    DB_USER / DB_PASSWORD 作为通用兜底

依赖（已装好）:
    pip install pymysql "psycopg[binary]" sqlalchemy cryptography

快速开始:
    import db

    rows = db.query("select id, name from project limit 5", kind="mysql")
    db.execute("insert into project(name) values(:name)", {"name": "张三"}, kind="mysql")

    with db.session("pg") as s:
        s.execute(text("update account set balance = balance - 100 where id = 1"))

环境变量覆盖（不设置则用下面的默认值）:
    DB_HOST  DB_CONNECT_TIMEOUT
    MYSQL_USER  MYSQL_PASSWORD  MYSQL_PORT  MYSQL_DB
    PG_USER     PG_PASSWORD     PG_PORT     PG_DB
    （DB_USER / DB_PASSWORD 作为通用兜底，未单独设置某库账号时生效）
"""

from __future__ import annotations

import os
import time
from contextlib import contextmanager
from typing import Any, Iterable, Iterator, Sequence
from urllib.parse import quote_plus

from sqlalchemy import create_engine, text
from sqlalchemy.engine import Engine
from sqlalchemy.orm import Session, sessionmaker

__all__ = [
    "CONF", "db_url", "get_engine", "query", "query_one", "scalar",
    "execute", "execute_many", "session", "mysql_conn", "pg_conn",
    "create_database", "drop_database", "list_databases",
    "health_check", "dispose_all",
]

# ---------------------------------------------------------------- 连接配置
CONF: dict[str, Any] = {
    "host": os.getenv("DB_HOST", "192.168.0.50"),
    "connect_timeout": int(os.getenv("DB_CONNECT_TIMEOUT", "8")),
    # MySQL
    "mysql_user": os.getenv("MYSQL_USER", os.getenv("DB_USER", "admin")),
    "mysql_password": os.getenv("MYSQL_PASSWORD", os.getenv("DB_PASSWORD", "")),
    "mysql_port": int(os.getenv("MYSQL_PORT", "3306")),
    "mysql_db": os.getenv("MYSQL_DB", ""),        # 空 = 不绑库，SQL 里用 库名.表名
    # PostgreSQL
    "pg_user": os.getenv("PG_USER", os.getenv("DB_USER", "postgres")),
    "pg_password": os.getenv("PG_PASSWORD", os.getenv("DB_PASSWORD", "")),
    "pg_port": int(os.getenv("PG_PORT", "5432")),
    "pg_db": os.getenv("PG_DB", "postgres"),
}

# 连接池参数：常驻 5 条，高峰最多再借 10 条；1 小时后回收，取连接前先探活
POOL: dict[str, Any] = {
    "pool_size": int(os.getenv("DB_POOL_SIZE", "5")),
    "max_overflow": int(os.getenv("DB_MAX_OVERFLOW", "10")),
    "pool_recycle": int(os.getenv("DB_POOL_RECYCLE", "1800")),
    "pool_timeout": int(os.getenv("DB_POOL_TIMEOUT", "15")),
    "pool_pre_ping": True,
    "future": True,
}

_PG_ALIASES = {"pg", "pgsql", "postgres", "postgresql"}


def _norm(kind: str) -> str:
    k = (kind or "mysql").strip().lower()
    return "pg" if k in _PG_ALIASES else "mysql"


def _cred(kind: str) -> tuple[str, str]:
    """按库取账号密码。"""
    if _norm(kind) == "pg":
        return CONF["pg_user"], CONF["pg_password"]
    return CONF["mysql_user"], CONF["mysql_password"]


def db_url(kind: str = "mysql", database: str | None = None) -> str:
    """拼出 SQLAlchemy 连接串。密码里的 @ : / 等字符会被正确转义。"""
    kind = _norm(kind)
    user, pwd = _cred(kind)
    pwd = quote_plus(pwd)
    user = quote_plus(user)
    if kind == "mysql":
        dbname = CONF["mysql_db"] if database is None else database
        return (
            f"mysql+pymysql://{user}:{pwd}@{CONF['host']}:{CONF['mysql_port']}/{dbname}"
            f"?charset=utf8mb4&connect_timeout={CONF['connect_timeout']}"
        )
    dbname = database or CONF["pg_db"]
    return (
        f"postgresql+psycopg://{user}:{pwd}@{CONF['host']}:{CONF['pg_port']}/{dbname}"
        f"?connect_timeout={CONF['connect_timeout']}"
    )


_engines: dict[tuple[str, str | None, bool], Engine] = {}


def get_engine(kind: str = "mysql", database: str | None = None,
               autocommit: bool = False, **overrides: Any) -> Engine:
    """
    取（并缓存）带连接池的 Engine。同一组参数只建一次，进程内复用。
    autocommit=True 用于 CREATE DATABASE 这类不能在事务块里执行的 DDL。
    """
    kind = _norm(kind)
    key = (kind, database, autocommit)
    eng = _engines.get(key)
    if eng is None:
        opts = dict(POOL)
        opts.update(overrides)
        if autocommit:
            opts["isolation_level"] = "AUTOCOMMIT"
        eng = create_engine(db_url(kind, database), **opts)
        _engines[key] = eng
    return eng


# ---------------------------------------------------------------- 查询
def query(sql: str, params: dict | Sequence | None = None,
          kind: str = "mysql", database: str | None = None) -> list[dict]:
    """执行 SELECT，返回 [{列: 值}, ...]。"""
    with get_engine(kind, database).connect() as conn:
        res = conn.execute(text(sql), params or {})
        return [dict(r._mapping) for r in res]


def query_one(sql: str, params: dict | Sequence | None = None,
              kind: str = "mysql", database: str | None = None) -> dict | None:
    """返回第一行，没有则 None。"""
    rows = query(sql, params, kind, database)
    return rows[0] if rows else None


def scalar(sql: str, params: dict | Sequence | None = None,
           kind: str = "mysql", database: str | None = None) -> Any:
    """返回第一行第一列，适合 select count(*)、select version()。"""
    with get_engine(kind, database).connect() as conn:
        return conn.execute(text(sql), params or {}).scalar()


# ---------------------------------------------------------------- 写入
def execute(sql: str, params: dict | Sequence | None = None,
            kind: str = "mysql", database: str | None = None) -> int:
    """执行 INSERT/UPDATE/DELETE/DDL，自动提交，返回影响行数。"""
    with get_engine(kind, database).begin() as conn:
        return conn.execute(text(sql), params or {}).rowcount


def execute_many(sql: str, seq_params: Iterable[dict],
                 kind: str = "mysql", database: str | None = None) -> int:
    """批量写入，返回影响行数。比拼 SQL 快很多。"""
    with get_engine(kind, database).begin() as conn:
        return conn.execute(text(sql), list(seq_params)).rowcount


# ---------------------------------------------------------------- 事务
@contextmanager
def session(kind: str = "mysql", database: str | None = None,
            expire_on_commit: bool = False) -> Iterator[Session]:
    """
    事务上下文：正常出块 commit，抛异常 rollback，最后关闭。
        with db.session("pg") as s:
            s.execute(text("delete from log where id=:i"), {"i": 1})
    """
    maker = sessionmaker(bind=get_engine(kind, database), expire_on_commit=expire_on_commit)
    s = maker()
    try:
        yield s
        s.commit()
    except Exception:
        s.rollback()
        raise
    finally:
        s.close()


# ---------------------------------------------------------------- 原生驱动（不想走 SQLAlchemy 时用）
@contextmanager
def mysql_conn(database: str | None = None, dict_cursor: bool = True) -> Iterator[Any]:
    """PyMySQL 原生连接，出块自动 commit，异常回滚。返回结果可直接 fetchall()。"""
    import pymysql
    conn = pymysql.connect(
        host=CONF["host"], port=CONF["mysql_port"], user=CONF["mysql_user"],
        password=CONF["mysql_password"], database=database or CONF["mysql_db"] or None,
        charset="utf8mb4", connect_timeout=CONF["connect_timeout"],
        cursorclass=pymysql.cursors.DictCursor if dict_cursor else pymysql.cursors.Cursor,
        autocommit=False,
    )
    try:
        yield conn
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


@contextmanager
def pg_conn(database: str | None = None) -> Iterator[Any]:
    """psycopg3 原生连接。"""
    import psycopg
    from psycopg.rows import dict_row
    user, pwd = _cred("pg")
    conn = psycopg.connect(
        host=CONF["host"], port=CONF["pg_port"], user=user,
        password=pwd, dbname=database or CONF["pg_db"],
        connect_timeout=CONF["connect_timeout"], row_factory=dict_row,
    )
    try:
        yield conn
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


# ---------------------------------------------------------------- 库级操作（需要高权限账号）
def create_database(name: str, kind: str = "mysql", if_not_exists: bool = True) -> None:
    """建库。PG 的 CREATE DATABASE 不能在事务里跑，这里走 AUTOCOMMIT 引擎。"""
    eng = get_engine(kind, database=CONF["pg_db"] if _norm(kind) == "pg" else None,
                     autocommit=True)
    with eng.connect() as conn:
        if _norm(kind) == "mysql":
            sql = f"create database {'if not exists ' if if_not_exists else ''}`{name}` character set utf8mb4"
        else:
            exists = conn.execute(text("select 1 from pg_database where datname=:n"),
                                  {"n": name}).scalar()
            if exists and if_not_exists:
                return
            sql = f'create database "{name}"'
        conn.execute(text(sql))


def drop_database(name: str, kind: str = "mysql", if_exists: bool = True) -> None:
    """删库。危险操作，调用前确认。"""
    eng = get_engine(kind, database=CONF["pg_db"] if _norm(kind) == "pg" else None,
                     autocommit=True)
    with eng.connect() as conn:
        kw = "if exists " if if_exists else ""
        conn.execute(text(f"drop database {kw}`{name}`" if _norm(kind) == "mysql"
                          else f'drop database {kw}"{name}"'))


def list_databases(kind: str = "mysql") -> list[str]:
    """列出所有业务库（已过滤系统库）。"""
    if _norm(kind) == "mysql":
        skip = {"information_schema", "mysql", "performance_schema", "sys"}
        return [r["Database"] for r in
                query("show databases", kind="mysql") if r["Database"] not in skip]
    skip = {"template0", "template1"}
    return [r["datname"] for r in
            query("select datname from pg_database where not datistemplate", kind="pg")
            if r["datname"] not in skip]


# ---------------------------------------------------------------- 自检
def health_check() -> dict:
    """两个库各打一次，返回版本 + 往返耗时，异常不抛出而是写进结果。"""
    out: dict[str, Any] = {}
    for kind in ("mysql", "pg"):
        t0 = time.time()
        try:
            ver = scalar("select version()", kind=kind)
            out[kind] = {
                "ok": True,
                "version": str(ver).split(",")[0],
                "latency_ms": round((time.time() - t0) * 1000, 1),
                "host": f"{CONF['host']}:{CONF['mysql_port'] if kind == 'mysql' else CONF['pg_port']}",
            }
        except Exception as e:  # noqa: BLE001
            out[kind] = {"ok": False, "error": f"{type(e).__name__}: {e}"}
    return out


def dispose_all() -> None:
    """关闭所有连接池。进程退出前或切换账号后调用。"""
    for eng in _engines.values():
        eng.dispose()
    _engines.clear()


# ---------------------------------------------------------------- 直接运行本文件 = 自检
if __name__ == "__main__":
    import json
    print("配置:", {k: v for k, v in CONF.items() if k != "mysql_password" and k != "pg_password"})
    print("\n[健康检查]")
    print(json.dumps(health_check(), ensure_ascii=False, indent=2))

    print("\n[MySQL 业务库]", list_databases("mysql"))
    print("[PG 业务库]", list_databases("pg"))
    dispose_all()
    print("\n全部通过。")
