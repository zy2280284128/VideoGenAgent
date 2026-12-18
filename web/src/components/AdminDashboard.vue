<script setup>
import { ref, computed, onMounted } from 'vue'
import {
  getStats, getModelUsage, getEvalReport, getDailyReports,
  getLatestAlert, getThresholds
} from '../api'

/* ---------------- 数据 ---------------- */
const stats = ref(null)
const modelUsage = ref([])
const report = ref({ sampleCount: 0, summary: {}, samples: [] })
const dailyReports = ref([])
const alert = ref(null)
const thresholds = ref(null)
const updatedAt = ref('—')
const loading = ref(false)

/* ---------------- 格式化 ---------------- */
const fmtNum = (n) => Number(n || 0).toLocaleString('en-US')
const pct = (v) => (v == null ? '—' : `${(Number(v) * 100).toFixed(1)}%`)
const fmtMs = (ms) => {
  const v = Number(ms || 0)
  if (v < 1000) return `${v}ms`
  if (v < 60_000) return `${(v / 1000).toFixed(1)}s`
  return `${(v / 60_000).toFixed(1)}min`
}
const fmtTime = (ts) => {
  if (!ts) return '—'
  const d = new Date(Number(ts))
  return d.toLocaleString('zh-CN', { hour12: false })
}

/* 汇总卡片派生 */
const cards = computed(() => {
  const s = stats.value || {}
  return [
    { key: 'total', label: '任务总数', value: fmtNum(s.totalTasks), sub: `完成 ${fmtNum(s.doneCount)} · 失败 ${fmtNum(s.failedCount)}`, icon: 'M4 5h16v11H4z M8 20h8' },
    { key: 'rate', label: '成功率', value: pct(s.successRate), sub: `运行中 ${fmtNum(s.runningCount)}`, icon: 'M12 3v18M5 10l7-7 7 7' },
    { key: 'elapsed', label: '平均耗时', value: fmtMs(s.avgElapsedMs), sub: '单任务平均', icon: 'M12 8v4l3 2' },
    { key: 'token', label: '总 Token', value: fmtNum(s.totalTokens), sub: '模型成本口径', icon: 'M13 2 4 14h6l-1 8 9-12h-6z' },
    { key: 'tool', label: '工具调用', value: fmtNum(s.totalToolCalls), sub: '编排链路累计', icon: 'M14.7 6.3a4 4 0 0 0-5.4 5.4L3 18l3 3 6.3-6.3a4 4 0 0 0 5.4-5.4l-2.6 2.6-2.7-2.7z' }
  ]
})

/* 评测概览指标 */
const evalMetrics = computed(() => {
  const sm = report.value?.summary || {}
  return [
    { key: 'pass', label: '产物合格率', value: pct(sm.artifactPassRate), desc: '三模块完整度达标' },
    { key: 'tool', label: '工具成功率', value: pct(sm.toolSuccessRate), desc: '工具调用成功占比' },
    { key: 'rag', label: '关键词命中率', value: pct(sm.ragHitRate), desc: '产物覆盖期望关键词' },
    { key: 'done', label: '任务成功率', value: pct(sm.successRate), desc: 'DONE 任务占比' }
  ]
})

const statusTone = (status) => {
  if (status === 'DONE') return 'done'
  if (status === 'FAILED') return 'fail'
  return 'run'
}

/* ---------------- 加载 ---------------- */
async function loadAll() {
  loading.value = true
  try {
    const [s, m, r, d, a, t] = await Promise.all([
      getStats(), getModelUsage(), getEvalReport(),
      getDailyReports(), getLatestAlert(), getThresholds()
    ])
    stats.value = s.data || null
    modelUsage.value = m.data || []
    report.value = r.data || report.value
    dailyReports.value = d.data || []
    alert.value = a.data || null
    thresholds.value = t.data || null
    updatedAt.value = new Date().toLocaleString('zh-CN', { hour12: false })
  } catch (e) {
    /* 看板接口失败保留空态，不抛断页面 */
  } finally {
    loading.value = false
  }
}

onMounted(loadAll)
</script>

<template>
  <div class="admin">
    <!-- 头部 -->
    <div class="ad-head">
      <div class="ad-head-txt">
        <h2>运营管理看板</h2>
        <p>任务成功率 · 模型成本 · 评测质量 · 定时预警 一览</p>
      </div>
      <div class="ad-head-right">
        <span class="ad-time">更新于 {{ updatedAt }}</span>
        <button class="ad-refresh" :disabled="loading" @click="loadAll">
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12a9 9 0 1 1-2.64-6.36M21 3v6h-6"/></svg>
          {{ loading ? '刷新中' : '刷新' }}
        </button>
      </div>
    </div>

    <!-- 汇总卡片 -->
    <div class="ad-cards">
      <div v-for="c in cards" :key="c.key" class="ad-card" :class="`c-${c.key}`">
        <div class="ad-card-ic">
          <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path :d="c.icon"/></svg>
        </div>
        <div class="ad-card-body">
          <span class="ad-card-label">{{ c.label }}</span>
          <b class="ad-card-value">{{ c.value }}</b>
          <span class="ad-card-sub">{{ c.sub }}</span>
        </div>
      </div>
    </div>

    <!-- 模型用量 + 评测概览 -->
    <div class="ad-grid">
      <section class="ad-panel">
        <header class="ad-panel-head">
          <div class="ad-ph"><span class="ad-ph-ic">M</span><div><b>模型用量对比</b><span>按模型分组的调用 / 成本 / 延迟</span></div></div>
        </header>
        <div class="ad-table-wrap">
          <table v-if="modelUsage.length">
            <thead><tr><th>模型</th><th>调用次数</th><th>成功率</th><th>Token</th><th>平均耗时</th></tr></thead>
            <tbody>
              <tr v-for="m in modelUsage" :key="m.model">
                <td class="td-model">{{ m.model }}</td>
                <td>{{ fmtNum(m.calls) }}</td>
                <td><span class="ad-rate" :class="Number(m.successRate) >= 0.7 ? 'good' : 'bad'">{{ pct(m.successRate) }}</span></td>
                <td>{{ fmtNum(m.totalTokens) }}</td>
                <td>{{ fmtMs(m.avgElapsedMs) }}</td>
              </tr>
            </tbody>
          </table>
          <div v-else class="ad-empty">暂无模型调用记录，提交生成任务后在此对比</div>
        </div>
      </section>

      <section class="ad-panel">
        <header class="ad-panel-head">
          <div class="ad-ph"><span class="ad-ph-ic">E</span><div><b>评测概览</b><span>自动化评测体系汇总指标</span></div></div>
        </header>
        <div class="eval-metrics">
          <div v-for="m in evalMetrics" :key="m.key" class="eval-metric">
            <div class="em-top"><span>{{ m.label }}</span><b>{{ m.value }}</b></div>
            <div class="em-bar"><i :style="{ width: m.value === '—' ? '0%' : m.value }"></i></div>
            <div class="em-desc">{{ m.desc }}</div>
          </div>
        </div>
      </section>
    </div>

    <!-- 评测样本明细 -->
    <section class="ad-panel">
      <header class="ad-panel-head">
        <div class="ad-ph"><span class="ad-ph-ic">S</span><div><b>评测样本明细</b><span>逐条样例的产物完整度与工具 / 命中指标</span></div></div>
        <span class="ad-count">{{ report.sampleCount }} 条</span>
      </header>
      <div class="ad-table-wrap tall">
        <table v-if="report.samples?.length">
          <thead><tr>
            <th>用例</th><th>状态</th><th>解构</th><th>角色</th><th>分镜</th><th>关键词命中</th><th>工具成功率</th><th>耗时</th><th>Token</th><th>备注</th>
          </tr></thead>
          <tbody>
            <tr v-for="(s, i) in report.samples" :key="i">
              <td class="td-model">{{ s.caseId }}</td>
              <td><span class="ad-status" :class="statusTone(s.status)">{{ s.status || '—' }}</span></td>
              <td>{{ pct(s.episodeCompleteness) }}</td>
              <td>{{ pct(s.characterCompleteness) }}</td>
              <td>{{ pct(s.storyboardCompleteness) }}</td>
              <td>{{ pct(s.keywordHit) }}</td>
              <td>{{ pct(s.toolSuccess) }}</td>
              <td>{{ fmtMs(s.elapsedMs) }}</td>
              <td>{{ fmtNum(s.tokens) }}</td>
              <td class="td-note">{{ s.note }}</td>
            </tr>
          </tbody>
        </table>
        <div v-else class="ad-empty">暂无评测样本，提交生成任务后自动纳入回放统计</div>
      </div>
    </section>

    <!-- 定时报表：告警 + 阈值 -->
    <div class="ad-grid">
      <section class="ad-panel">
        <header class="ad-panel-head">
          <div class="ad-ph"><span class="ad-ph-ic">A</span><div><b>最新预警</b><span>阈值越界记录（定时报表触发）</span></div></div>
        </header>
        <div v-if="alert" class="alert-box">
          <div class="alert-date">{{ alert.date }} · {{ fmtTime(alert.ts) }}</div>
          <ul class="alert-list">
            <li v-for="(b, i) in alert.breaches" :key="i">{{ b }}</li>
          </ul>
        </div>
        <div v-else class="ad-empty ok">当前各项指标正常，暂无阈值越界告警</div>
      </section>

      <section class="ad-panel">
        <header class="ad-panel-head">
          <div class="ad-ph"><span class="ad-ph-ic">T</span><div><b>报表阈值配置</b><span>成功率 / 失败数 / 耗时 / Token 告警线</span></div></div>
        </header>
        <div v-if="thresholds" class="th-grid">
          <div class="th-item"><span>报表开关</span><b :class="thresholds.enabled ? 'on' : 'off'">{{ thresholds.enabled ? '启用' : '关闭' }}</b></div>
          <div class="th-item"><span>成功率下限</span><b>{{ pct(thresholds.minSuccessRate) }}</b></div>
          <div class="th-item"><span>失败数上限</span><b>{{ fmtNum(thresholds.maxFailedCount) }}</b></div>
          <div class="th-item"><span>平均耗时上限</span><b>{{ fmtMs(thresholds.maxAvgElapsedMs) }}</b></div>
          <div class="th-item"><span>Token 上限</span><b>{{ fmtNum(thresholds.maxTotalTokens) }}</b></div>
          <div class="th-item"><span>Webhook</span><b :class="thresholds.alertWebhook === 'configured' ? 'on' : 'off'">{{ thresholds.alertWebhook === 'configured' ? '已配置' : '未配置' }}</b></div>
        </div>
        <div v-else class="ad-empty">阈值配置未加载</div>
      </section>
    </div>

    <!-- 日报历史 -->
    <section class="ad-panel">
      <header class="ad-panel-head">
        <div class="ad-ph"><span class="ad-ph-ic">D</span><div><b>定时日报历史</b><span>每日聚合的任务统计快照（保留 30 天）</span></div></div>
        <span class="ad-count">{{ dailyReports.length }} 天</span>
      </header>
      <div class="ad-table-wrap">
        <table v-if="dailyReports.length">
          <thead><tr><th>日期</th><th>总数</th><th>完成</th><th>失败</th><th>运行中</th><th>成功率</th><th>平均耗时</th><th>Token</th><th>工具调用</th></tr></thead>
          <tbody>
            <tr v-for="(d, i) in dailyReports" :key="i">
              <td class="td-model">{{ d.date }}</td>
              <td>{{ fmtNum(d.totalTasks) }}</td>
              <td>{{ fmtNum(d.doneCount) }}</td>
              <td>{{ fmtNum(d.failedCount) }}</td>
              <td>{{ fmtNum(d.runningCount) }}</td>
              <td><span class="ad-rate" :class="Number(d.successRate) >= 0.7 ? 'good' : 'bad'">{{ pct(d.successRate) }}</span></td>
              <td>{{ fmtMs(d.avgElapsedMs) }}</td>
              <td>{{ fmtNum(d.totalTokens) }}</td>
              <td>{{ fmtNum(d.totalToolCalls) }}</td>
            </tr>
          </tbody>
        </table>
        <div v-else class="ad-empty">暂无定时日报，等待定时任务聚合或手动触发一次生成任务</div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.admin{display:flex;flex-direction:column;gap:18px}

/* 头部 */
.ad-head{display:flex;align-items:center;justify-content:space-between;gap:16px;flex-wrap:wrap;padding:6px 2px 0}
.ad-head-txt h2{font-size:24px;font-weight:800;letter-spacing:-.01em;display:flex;align-items:center;gap:10px}
.ad-head-txt h2::before{content:"";width:6px;height:18px;border-radius:3px;background:var(--grad);display:block}
.ad-head-txt p{font-size:13px;color:var(--muted);margin-top:6px}
.ad-head-right{display:flex;align-items:center;gap:12px}
.ad-time{font-family:var(--mono);font-size:11.5px;color:var(--muted)}
.ad-refresh{
  display:inline-flex;align-items:center;gap:7px;height:38px;padding:0 15px;border-radius:12px;
  font-size:13px;font-weight:600;color:#fff;background:var(--grad);background-size:160% 160%;
  box-shadow:0 14px 26px -14px rgba(88,80,255,.9), inset 0 1px 0 rgba(255,255,255,.4);transition:.2s;
}
.ad-refresh:hover{transform:translateY(-1px);background-position:100% 50%}
.ad-refresh:disabled{opacity:.6;pointer-events:none}

/* 汇总卡片 */
.ad-cards{display:grid;grid-template-columns:repeat(5,minmax(0,1fr));gap:14px}
.ad-card{
  position:relative;display:flex;gap:12px;padding:17px 16px;border-radius:var(--r-lg);
  background:rgba(255,255,255,.82);border:1px solid rgba(255,255,255,.9);
  box-shadow:var(--shadow-card);overflow:hidden;transition:transform .22s, box-shadow .22s;
}
.ad-card:hover{transform:translateY(-3px);box-shadow:0 30px 50px -30px rgba(40,50,120,.85)}
.ad-card::before{content:"";position:absolute;inset:0 0 auto;height:1px;background:linear-gradient(90deg,transparent,rgba(108,92,255,.4),rgba(34,199,232,.4),transparent);opacity:.8}
.ad-card-ic{
  width:40px;height:40px;border-radius:13px;display:grid;place-items:center;flex-shrink:0;
  background:linear-gradient(140deg,rgba(108,92,255,.13),rgba(34,199,232,.13));color:#5B4BE8;border:1px solid rgba(108,92,255,.14);
}
.c-rate .ad-card-ic{background:linear-gradient(140deg,rgba(32,210,160,.15),rgba(34,199,232,.13));color:#10A87F}
.c-token .ad-card-ic{background:linear-gradient(140deg,rgba(77,139,255,.15),rgba(108,92,255,.13));color:#3E6FE0}
.ad-card-body{display:flex;flex-direction:column;gap:3px;min-width:0}
.ad-card-label{font-size:11.5px;color:var(--muted)}
.ad-card-value{font-family:var(--mono);font-size:22px;font-weight:700;line-height:1.2;background:var(--grad);-webkit-background-clip:text;background-clip:text;color:transparent}
.ad-card-sub{font-size:10.5px;color:var(--faint);white-space:nowrap;overflow:hidden;text-overflow:ellipsis}

/* 面板 */
.ad-grid{display:grid;grid-template-columns:1.15fr .85fr;gap:16px}
.ad-panel{
  position:relative;border-radius:var(--r-xl);background:rgba(255,255,255,.78);
  border:1px solid rgba(255,255,255,.9);box-shadow:var(--shadow-card);padding:18px 20px;
}
.ad-panel::before{content:"";position:absolute;inset:0 0 auto;height:1px;border-radius:var(--r-xl) var(--r-xl) 0 0;background:linear-gradient(90deg,transparent,rgba(108,92,255,.45),rgba(34,199,232,.45),transparent);opacity:.8}
.ad-panel-head{display:flex;align-items:center;justify-content:space-between;gap:12px;margin-bottom:14px}
.ad-ph{display:flex;align-items:center;gap:10px}
.ad-ph-ic{
  width:30px;height:30px;border-radius:10px;display:grid;place-items:center;font-family:var(--mono);font-size:12px;font-weight:700;color:#5B4BE8;
  background:linear-gradient(140deg,rgba(108,92,255,.13),rgba(34,199,232,.13));border:1px solid rgba(108,92,255,.14);
}
.ad-ph div{display:flex;flex-direction:column}
.ad-ph b{font-size:14px;font-weight:700}
.ad-ph span{font-size:11px;color:var(--muted);margin-top:2px}
.ad-count{font-family:var(--mono);font-size:11px;color:#4B3FE4;background:rgba(108,92,255,.08);border:1px solid rgba(108,92,255,.12);padding:5px 11px;border-radius:999px}

/* 表格 */
.ad-table-wrap{overflow-y:auto;max-height:340px;border-radius:14px}
.ad-table-wrap.tall{max-height:420px}
table{width:100%;border-collapse:collapse;font-size:12.5px}
thead th{
  position:sticky;top:0;text-align:left;font-size:10.5px;font-weight:600;color:var(--muted);letter-spacing:.04em;
  padding:9px 10px;background:#F6F7FD;border-bottom:1px solid rgba(18,26,66,.06);white-space:nowrap;
}
tbody td{padding:10px;border-bottom:1px solid rgba(18,26,66,.05);color:#3B4266;white-space:nowrap}
tbody tr:last-child td{border-bottom:none}
tbody tr:hover{background:rgba(108,92,255,.04)}
.td-model{font-weight:600;color:#2C3355;max-width:160px;overflow:hidden;text-overflow:ellipsis}
.td-note{white-space:normal;color:var(--muted);max-width:220px}
.ad-rate{font-family:var(--mono);font-weight:600}
.ad-rate.good{color:#0E9B76}
.ad-rate.bad{color:#E8623F}
.ad-status{display:inline-flex;align-items:center;height:24px;padding:0 9px;border-radius:8px;font-family:var(--mono);font-size:10.5px;font-weight:600}
.ad-status.done{color:#129870;background:rgba(32,210,160,.12)}
.ad-status.fail{color:#D8553A;background:rgba(255,139,107,.14)}
.ad-status.run{color:#4B3FE4;background:rgba(108,92,255,.1)}

/* 评测概览 */
.eval-metrics{display:grid;grid-template-columns:1fr 1fr;gap:14px}
.eval-metric{padding:15px 16px;border-radius:15px;background:linear-gradient(180deg,#FCFCFF,#F6F7FD);border:1px solid rgba(18,26,66,.055)}
.em-top{display:flex;align-items:center;justify-content:space-between;gap:8px}
.em-top span{font-size:12px;color:#5A6285}
.em-top b{font-family:var(--mono);font-size:18px;font-weight:700;color:#2C3355}
.em-bar{height:6px;border-radius:6px;background:rgba(108,92,255,.1);margin:11px 0 8px;overflow:hidden}
.em-bar i{display:block;height:100%;border-radius:6px;background:var(--grad);background-size:220% 100%;animation:barShine 2.8s linear infinite}
.em-desc{font-size:10.5px;color:var(--faint)}

/* 告警 */
.alert-box{display:flex;flex-direction:column;gap:10px;padding:15px 16px;border-radius:15px;background:rgba(255,139,107,.08);border:1px solid rgba(255,139,107,.2)}
.alert-date{font-family:var(--mono);font-size:11.5px;color:#E8623F;font-weight:600}
.alert-list{display:flex;flex-direction:column;gap:8px;margin:0;padding-left:18px}
.alert-list li{font-size:12.5px;color:#5C3A2E;line-height:1.6}

/* 阈值 */
.th-grid{display:grid;grid-template-columns:1fr 1fr;gap:12px}
.th-item{display:flex;align-items:center;justify-content:space-between;gap:10px;padding:12px 14px;border-radius:13px;background:#F6F7FD;border:1px solid rgba(18,26,66,.05)}
.th-item span{font-size:12px;color:#5A6285}
.th-item b{font-family:var(--mono);font-size:13px;font-weight:700;color:#2C3355}
.th-item b.on{color:#0E9B76}
.th-item b.off{color:var(--faint)}

.ad-empty{padding:30px 16px;text-align:center;font-size:12.5px;color:var(--muted);border:1px dashed rgba(18,26,66,.12);border-radius:14px;background:rgba(255,255,255,.5)}
.ad-empty.ok{color:#0E9B76;border-color:rgba(32,210,160,.25);background:rgba(32,210,160,.06)}

@media(max-width:1180px){
  .ad-cards{grid-template-columns:repeat(3,minmax(0,1fr))}
  .ad-grid{grid-template-columns:1fr}
}
@media(max-width:720px){
  .ad-cards{grid-template-columns:repeat(2,minmax(0,1fr))}
  .eval-metrics,.th-grid{grid-template-columns:1fr}
}
</style>
