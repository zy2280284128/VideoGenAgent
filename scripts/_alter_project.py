import os
import pymysql

c = pymysql.connect(
    host=os.getenv("DB_HOST", "192.168.0.50"),
    port=int(os.getenv("MYSQL_PORT", "3306")),
    user=os.getenv("MYSQL_USER", "admin"),
    password=os.getenv("MYSQL_PASSWORD", ""),
    database=os.getenv("MYSQL_DB", "video_agent"),
    charset="utf8mb4",
)
cur = c.cursor()
cur.execute("SHOW COLUMNS FROM project")
cols = {r[0] for r in cur.fetchall()}
if 'episode_count' not in cols:
    cur.execute('ALTER TABLE project ADD COLUMN episode_count INT DEFAULT 1')
    print('added episode_count')
else:
    print('episode_count exists')
if 'episode_duration' not in cols:
    cur.execute('ALTER TABLE project ADD COLUMN episode_duration INT DEFAULT 10')
    print('added episode_duration')
else:
    print('episode_duration exists')
c.commit()
cur.execute('SHOW COLUMNS FROM project')
for r in cur.fetchall():
    print(r[0], r[1])
c.close()
