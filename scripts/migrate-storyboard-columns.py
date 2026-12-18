# -*- coding: utf-8 -*-
"""
幂等迁移：给 video_agent.storyboard 补台词/音效/景别/时长/场景/角色列。
重复执行不会重复加列；列已存在则跳过。
"""
import sys
from pathlib import Path

import db

ROOT = Path(__file__).resolve().parent.parent
MYSQL_DB = "video_agent"

# 列名 -> 建列 DDL
COLUMNS = {
    "dialogue": "TEXT",
    "sound": "VARCHAR(255)",
    "shot_type": "VARCHAR(32)",
    "duration": "VARCHAR(16)",
    "scene": "VARCHAR(255)",
    "role": "VARCHAR(128)",
}


def column_exists(conn, table, column):
    row = conn.execute(
        db.text(
            "SELECT 1 FROM information_schema.columns "
            "WHERE table_schema = :db AND table_name = :t AND column_name = :c"
        ),
        {"db": MYSQL_DB, "t": table, "c": column},
    ).first()
    return row is not None


def main():
    engine = db.get_engine("mysql", MYSQL_DB)
    with engine.begin() as conn:
        for col, ddl in COLUMNS.items():
            if column_exists(conn, "storyboard", col):
                print(f"[skip] storyboard.{col} 已存在")
                continue
            conn.execute(
                db.text(f"ALTER TABLE storyboard ADD COLUMN {col} {ddl}")
            )
            print(f"[add ] storyboard.{col} {ddl}")
    db.dispose_all()
    print("迁移完成。")


if __name__ == "__main__":
    try:
        main()
    except Exception as e:  # noqa: BLE001
        print("迁移失败:", e)
        sys.exit(1)
