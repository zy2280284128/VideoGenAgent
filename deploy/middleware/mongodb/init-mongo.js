// ============================================================
// MongoDB 初始化脚本（首次启动自动执行，或在 mongo shell 手动执行）
// 库：video_agent
// 集合：
//   drafts    任务草稿 / 中间产物 / 非结构化 JSON
//   templates  模板锚点（人设、风格、分镜模板）
// 索引：按 projectId、createdAt 高频查询与排序
// ============================================================

db = db.getSiblingDB("video_agent");

// 草稿/中间产物
db.drafts.createCollection("drafts");
db.drafts.createIndex({ projectId: 1, createdAt: -1 });
db.drafts.createIndex({ taskId: 1 });
db.drafts.createIndex({ bizType: 1 });

// 模板锚点
db.templates.createCollection("templates");
db.templates.createIndex({ bizType: 1, updatedAt: -1 });

print("[init-mongo] video_agent indexes ready");
