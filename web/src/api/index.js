import axios from 'axios'

const http = axios.create({ baseURL: '/', timeout: 30000 })

/** 提交生成任务，返回 taskId；episodeCount 集数、episodeDuration 每集时长(秒) */
export const runWorkflow = (synopsis, episodeCount, episodeDuration) =>
  http.post('/workflow/run', { synopsis, episodeCount, episodeDuration }).then((r) => r.data)

/** 查询任务状态、用量与聚合结果（含推理轨迹） */
export const getTask = (taskId) =>
  http.get(`/workflow/task/${taskId}`).then((r) => r.data)

/** 单独查询任务推理轨迹 */
export const getTrajectory = (taskId) =>
  http.get(`/workflow/task/${taskId}/trajectory`).then((r) => r.data)

/** 作品库：全部项目列表（含角色/分镜数、设定集数与每集时长） */
export const getProjects = () =>
  http.get('/content/projects').then((r) => r.data)

/** 按项目 ID 取聚合内容（点击作品库卡片回填到画布） */
export const getProject = (projectId) =>
  http.get(`/workflow/project/${projectId}`).then((r) => r.data)

/* ---------------- 运营管理看板 ---------------- */

/** 任务汇总统计：总数 / 状态分布 / 成功率 / 平均耗时 / token / 工具调用 */
export const getStats = () =>
  http.get('/workflow/stats').then((r) => r.data)

/** 多模型用量对比：按模型分组的调用次数 / 成功率 / token / 平均耗时 */
export const getModelUsage = () =>
  http.get('/llm/model/usage').then((r) => r.data)

/** 自动化评测报告：合格率 / 工具成功率 / 关键词命中率 / 逐条样本 */
export const getEvalReport = () =>
  http.get('/workflow/eval/report').then((r) => r.data)

/** 离线评测集用例清单 */
export const getEvalCases = () =>
  http.get('/workflow/eval/cases').then((r) => r.data)

/** 定时日报列表（按日期倒序） */
export const getDailyReports = () =>
  http.get('/workflow/report/daily').then((r) => r.data)

/** 最新一条阈值预警；无越界记录时 data 为 null */
export const getLatestAlert = () =>
  http.get('/workflow/report/alert').then((r) => r.data)

/** 报表开关与阈值配置 */
export const getThresholds = () =>
  http.get('/workflow/report/thresholds').then((r) => r.data)
