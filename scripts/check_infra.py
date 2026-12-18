# -*- coding: utf-8 -*-
"""
check_infra.py —— 只读核查 192.168.0.50 上工程依赖的中间件与模型，输出可用性/缺件清单。
不做任何写入。统一连接层见 db.py。

依赖：pymysql psycopg[binary] redis（本机已装）；HTTP 走标准库 urllib。
"""
import json
import os
import socket
import urllib.request
from urllib.error import URLError

import db

HOST = "192.168.0.50"
MYSQL_DB = "video_agent"
PG_DB = "video_agent_vector"
MYSQL_TABLES = ["project", "script", "character_profile", "storyboard"]
REQUIRED_OLLAMA = {"qwen2.5:1.5b", "qwen3:4b", "bge-m3"}

REDIS_CFG = {"host": HOST, "port": 6379, "password": os.getenv("REDIS_PASSWORD", ""),
             "socket_timeout": 3, "protocol": 2}


def section(title: str):
    print("\n" + "=" * 8 + " " + title + " " + "=" * 8)


def check_mysql():
    section("MySQL 3306 / 库 video_agent")
    try:
        ver = db.scalar("SELECT version()", kind="mysql", database=MYSQL_DB)
        print(f"版本: {str(ver).split(',')[0]}")
        for t in MYSQL_TABLES:
            row = db.query_one(
                "SELECT count(*) AS cnt FROM information_schema.tables "
                "WHERE table_schema=:db AND table_name=:t",
                {"db": MYSQL_DB, "t": t}, kind="mysql",
            )
            exists = row and row["cnt"] == 1
            cnt = None
            if exists:
                cnt = db.scalar(f"SELECT count(*) FROM `{t}`", kind="mysql", database=MYSQL_DB)
            print(f"  表 {t:18s} {'存在' if exists else '缺失'}  行数={cnt}")
    except Exception as e:  # noqa: BLE001
        print("  连接/查询失败:", type(e).__name__, e)


def check_pg():
    section("PostgreSQL 5432 / 库 video_agent_vector")
    try:
        ver = db.scalar("SELECT version()", kind="pg", database=PG_DB)
        print(f"版本: {str(ver).split('on')[0].strip()}")
        ext = db.query_one(
            "SELECT extversion FROM pg_extension WHERE extname='vector'",
            kind="pg", database=PG_DB,
        )
        avail = db.query_one(
            "SELECT default_version FROM pg_available_extensions WHERE name='vector'",
            kind="pg", database=PG_DB,
        )
        print(f"  pgvector 已安装: {ext['extversion'] if ext else '否'}"
              f"  | 可安装版本: {avail['default_version'] if avail else '否(需先装扩展包)'}")
        tbl = db.query_one(
            "SELECT count(*) AS cnt FROM information_schema.tables WHERE table_name='kb_doc'",
            kind="pg", database=PG_DB,
        )
        if tbl and tbl["cnt"] == 1:
            cols = db.query(
                "SELECT column_name, data_type FROM information_schema.columns WHERE table_name='kb_doc'",
                kind="pg", database=PG_DB,
            )
            dim = db.scalar("SELECT count(*) FROM kb_doc", kind="pg", database=PG_DB)
            print(f"  kb_doc 存在  行数={dim}  列={[c['column_name'] for c in cols]}")
        else:
            print("  kb_doc 缺失（rag 服务首次启动会自动建表）")
    except Exception as e:  # noqa: BLE001
        print("  连接/查询失败:", type(e).__name__, e)


def check_redis():
    section("Redis 6379")
    try:
        import redis
        for db_no in (0, 1):
            r = redis.Redis(db=db_no, **REDIS_CFG)
            pong = r.ping()
            print(f"  db={db_no} ping={'OK' if pong else 'FAIL'}  keys={r.dbsize()}")
    except Exception as e:  # noqa: BLE001
        print("  连接失败:", type(e).__name__, e)


def http_json(url: str, timeout: int = 5):
    req = urllib.request.Request(url, headers={"Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.status, json.loads(resp.read().decode("utf-8"))


def check_ollama():
    section("Ollama 11434")
    try:
        status, body = http_json(f"http://{HOST}:11434/api/tags")
        names = [m["name"] for m in body.get("models", [])]
        # Ollama 标签可能带 :latest 后缀，规范化后再比对（无前缀名可被服务端解析）
        norm = {n.rsplit(":", 1)[0] if n.endswith(":latest") else n for n in names}
        print(f"  HTTP {status}  已拉模型: {names}")
        missing = REQUIRED_OLLAMA - norm
        print(f"  必需模型缺失: {sorted(missing) if missing else '无'}")
    except (URLError, socket.timeout, Exception) as e:  # noqa: BLE001
        print("  探测失败:", type(e).__name__, e)


def check_nacos():
    section("Nacos 8848")
    try:
        status, body = http_json(f"http://{HOST}:8848/nacos/actuator/health")
        print(f"  actuator/health HTTP {status}  状态={body.get('status', body)}")
    except Exception as e:  # noqa: BLE001
        print("  探测失败:", type(e).__name__, e)


def check_open_ports():
    section("端口连通性")
    for name, port in [("MySQL", 3306), ("Redis", 6379), ("PG", 5432),
                      ("Nacos", 8848), ("Ollama", 11434),
                      ("RocketMQ-NS", 9876), ("RocketMQ-Broker", 10911),
                      ("MongoDB", 27017), ("Milvus", 19530), ("Kafka", 9092)]:
        s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        s.settimeout(1.2)
        try:
            s.connect((HOST, port))
            print(f"  {name:10s} {port}  OPEN")
        except Exception:  # noqa: BLE001
            print(f"  {name:10s} {port}  closed/无")
        finally:
            s.close()


if __name__ == "__main__":
    check_open_ports()
    check_mysql()
    check_pg()
    check_redis()
    check_ollama()
    check_nacos()
    db.dispose_all()
    print("\n核查完成。")
