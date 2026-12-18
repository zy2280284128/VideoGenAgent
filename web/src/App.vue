<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { runWorkflow, getTask, getProjects, getProject } from './api'
import TrajectoryPanel from './components/TrajectoryPanel.vue'
import AdminDashboard from './components/AdminDashboard.vue'

/* 视图：studio 创作台 / admin 运营管理看板 */
const view = ref('studio')
function switchView(v) {
  view.value = v
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

/* ---------------- 阶段定义（对齐后端状态机） ---------------- */
const STAGES = [
  { key: 'IDEA',       t: '创意输入', en: 'IDEA' },
  { key: 'SCRIPT',     t: '剧集大纲', en: 'SCRIPT' },
  { key: 'CHARACTER',  t: '角色设定', en: 'CHARACTER' },
  { key: 'STORYBOARD', t: '分镜拆解', en: 'STORYBOARD' },
  { key: 'KEYFRAME',   t: '关键帧',   en: 'KEYFRAME' },
  { key: 'FILM',       t: '视频片段', en: 'FILM' }
]

/* 后端状态 → 当前阶段索引 */
const STAGE_OF = {
  QUEUED: 0,
  DECOMPOSING: 1,
  DESIGNING: 2,
  STORYBOARDING: 3,
  IMAGING: 4,
  VIDEOING: 5
}

const STATUS_TEXT = {
  QUEUED: '排队中',
  DECOMPOSING: '剧集解构中',
  DESIGNING: '角色设计中',
  STORYBOARDING: '分镜规划中',
  IMAGING: '生成关键帧',
  VIDEOING: '生成视频片段',
  DONE: '已完成',
  FAILED: '失败'
}

const IDEAS = [
  '小猫小猪打架，皮克斯 3D 风格，快节奏对打，结尾和解',
  '赛博城市雨夜，霓虹倒影里的追逐，电影感运镜，冷色调',
  '国风水墨，白衣剑客在竹林起舞，慢镜与飞叶，留白构图',
  '手冲咖啡产品广告，晨光与蒸汽，微距质感，极简白底'
]

/* ---------------- 状态 ---------------- */
const synopsis = ref('')
const episodeCount = ref(6)
const episodeDuration = ref(10)
const task = ref(null)
const result = ref(null)
const projects = ref([])
const selectedStage = ref(0)
let timer = null

/* 最近任务记忆：刷新/重开后回填，避免编排画布恒空 */
const LAST_TASK_KEY = 'va:lastTaskId'

async function restoreLastTask() {
  const last = localStorage.getItem(LAST_TASK_KEY)
  if (!last) return
  try {
    const t = await getTask(last)
    if (t && t.data) {
      task.value = t.data
      result.value = t.data.result
      if (!['DONE', 'FAILED'].includes(t.data.status)) poll(last)
    }
  } catch (e) {
    /* 历史任务已过期或后端不可用，忽略 */
  }
}

/* 作品库：拉取全部项目 */
async function loadProjects() {
  try {
    const r = await getProjects()
    projects.value = r.data || []
  } catch (e) {
    projects.value = []
  }
}

function statusTextOf(status) {
  return STATUS_TEXT[status] || status || '未知'
}

function statusClass(status) {
  if (status === 'DONE') return 'done'
  if (status === 'FAILED') return 'fail'
  if (['QUEUED', 'DECOMPOSING', 'DESIGNING', 'STORYBOARDING', 'IMAGING', 'VIDEOING'].includes(status)) return 'run'
  return 'idle'
}

/* 点击作品库卡片：加载该项目聚合内容并回填到编排画布 */
async function openProject(projectId) {
  if (!projectId) return
  try {
    const r = await getProject(projectId)
    result.value = r.data || null
    task.value = { ...(task.value || {}), projectId, status: 'DONE' }
    document.querySelector('#workspace')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  } catch (e) {
    toast('项目加载失败，请稍后重试')
  }
}

onMounted(() => { restoreLastTask(); loadProjects() })

/* ---------------- 派生：节点状态 ---------------- */
const currentStageIdx = computed(() => {
  const st = task.value?.status
  if (st === 'DONE') return STAGES.length - 1
  return STAGE_OF[st] ?? 0
})

const nodeStatuses = computed(() => {
  const st = task.value?.status
  if (st === 'DONE') return STAGES.map(() => 'done')
  if (st === 'FAILED') {
    const idx = currentStageIdx.value
    return STAGES.map((_, i) => (i < idx ? 'done' : i === idx ? 'fail' : 'idle'))
  }
  const cur = currentStageIdx.value
  return STAGES.map((_, i) => (i < cur ? 'done' : i === cur ? 'run' : 'idle'))
})

const progress = computed(() => {
  const st = task.value?.status
  const map = { QUEUED: 6, DECOMPOSING: 26, DESIGNING: 48, STORYBOARDING: 66, IMAGING: 84, VIDEOING: 96 }
  if (st === 'DONE') return 100
  return map[st] ?? 4
})

const statusText = computed(() => (task.value ? STATUS_TEXT[task.value.status] || task.value.status : '等待创作'))
const isDone = computed(() => task.value?.status === 'DONE')
const isFailed = computed(() => task.value?.status === 'FAILED')
const running = computed(() => task.value && !['DONE', 'FAILED'].includes(task.value.status))
/* 提交请求在途：按钮即时进入禁用/加载态，避免点击后无反馈 */
const submitting = ref(false)
const busy = computed(() => running.value || submitting.value)

/* ---------------- 派生：聚合结果 ---------------- */
/* 剥离模型吐出的冗余标签前缀（场景：/画面：/对话：…），避免与前端标签重复 */
const LABEL_RE = /^\s*(场景|画面|对话|台词|音效|道具|表情|动作|角色|景别|时长|正面|侧面|背面|服饰|配色|小传|人物小传)\s*[:：]\s*/
function clean(v) {
  if (v == null) return v
  let s = String(v)
  while (LABEL_RE.test(s)) s = s.replace(LABEL_RE, '')
  return s.trim()
}

function cleanAppearance(a) {
  if (!a) return a
  return {
    ...a,
    front: clean(a.front), side: clean(a.side), body: clean(a.body),
    back: clean(a.back), outfit: clean(a.outfit), color: clean(a.color)
  }
}

const episodes = computed(() =>
  (result.value?.script?.episodes || []).map(e => ({
    ...e,
    title: clean(e.title), hook: clean(e.hook), conflict: clean(e.conflict),
    cliffhanger: clean(e.cliffhanger), reversal: clean(e.reversal)
  }))
)
const characters = computed(() =>
  (result.value?.characters || []).map(c => ({
    ...c,
    name: clean(c.name), profile: clean(c.profile),
    appearance: cleanAppearance(c.appearance)
  }))
)
const storyboards = computed(() =>
  (result.value?.storyboards || []).map(s => ({
    ...s,
    scene: clean(s.scene), role: clean(s.role), prompt: clean(s.prompt),
    action: clean(s.action), emotion: clean(s.emotion), prop: clean(s.prop),
    dialogue: clean(s.dialogue), sound: clean(s.sound),
    shotType: clean(s.shotType), duration: clean(s.duration)
  }))
)

/* 分镜按集分组：第 N 集 → 该集镜头列表 */
const shotGroups = computed(() => {
  const map = new Map()
  storyboards.value.forEach(s => {
    const ep = s.episodeNo || 1
    if (!map.has(ep)) map.set(ep, { episodeNo: ep, shots: [] })
    map.get(ep).shots.push(s)
  })
  return [...map.values()].sort((a, b) => a.episodeNo - b.episodeNo)
})

/* 阶段面板详情（按选中阶段） */
const stageDetail = computed(() => {
  const idx = selectedStage.value
  const d = STAGES[idx]
  const rows = []
  const shots = storyboards.value.map((s, i) => ({
    seq: s.seq ?? i + 1,
    title: `镜${s.seq ?? i + 1} · ${s.shotType || '中景'} · ${s.duration || '3s'}`,
    prompt: s.prompt || '',
    dialogue: s.dialogue || '',
    sound: s.sound || '',
    prop: s.prop && s.prop !== '无' ? s.prop : ''
  }))
  if (idx === 0) {
    rows.push(['PROMPT', synopsis.value || '（待输入一句话梗概）'])
    rows.push(['STYLE', '皮克斯 3D · 暖色调'])
    rows.push(['OUTPUT', '15s · 16:9 · 1080P'])
  } else if (idx === 1) {
    episodes.value.forEach((e, i) => rows.push([String(i + 1).padStart(2, '0'), `${e.title || '第' + (i + 1) + '集'} · 钩子：${e.hook || '—'}`]))
  } else if (idx === 2) {
    characters.value.forEach((c, i) => rows.push([String(i + 1).padStart(2, '0'), `${c.name || '角色'} · ${c.profile || ''}`]))
  }
  const descMap = {
    0: '把你的故事变成结构化的创作指令',
    1: 'Agent 正在拆解剧集大纲，规划分集节奏',
    2: '生成角色设定，锁定形象一致性',
    3: '按镜头切分，规划运镜与节奏',
    4: '逐镜生成关键画面，锁定构图与光影',
    5: '合成片段并拼接成片，校验转场'
  }
  return { ...d, desc: descMap[idx], rows, shots }
})

/* 关键帧缩略图：真实分镜优先，缺省用本地示例图兜底 */
const FRAME_FALLBACK = ['/assets/k01.jpg', '/assets/k04.jpg', '/assets/sheet.jpg', '/assets/k07.jpg']
const frames = computed(() => {
  const list = storyboards.value.slice(0, 4)
  return Array.from({ length: 4 }, (_, i) => {
    const sb = list[i]
    return {
      tag: sb ? `K ${String(i + 1).padStart(2, '0')}` : `SHEET 0${i + 1}`,
      src: sb?.imageUrl || FRAME_FALLBACK[i],
      cap: sb ? `镜${sb.seq ?? i + 1} · ${sb.shotType || '中景'} · ${sb.duration || '3s'}` : ['角色三视图', '镜头 01 · 登场', '镜头 02 · 冲刺', '镜头 03 · 对峙'][i]
    }
  })
})

/* 画廊示例（点击带入创作台） */
const GALLERY = [
  { prompt: '小猫在聚光灯下走上擂台，皮克斯 3D 风格，暖色逆光，电影感开场，4 秒', img: '/assets/k01.jpg', title: '擂台之上', meta: '3D 动画 · 暖色调 · 分镜 8 镜', dur: '00:15' },
  { prompt: '小猪穿蓝色护甲向前冲刺，扬尘与光束，动感镜头，皮克斯 3D 风格，3 秒', img: '/assets/k04.jpg', title: '风暴冲刺', meta: '动感运镜 · 粒子扬尘 · 快切', dur: '00:08' },
  { prompt: '小猫和小猪在夕阳下的擂台对峙，薄雾与侧逆光，紧张又可爱的氛围，皮克斯 3D 风格，5 秒', img: '/assets/k07.jpg', title: '最后回合', meta: '逆光氛围 · 慢镜收尾 · 情感高潮', dur: '00:12' }
]

/* ---------------- 交互 ---------------- */
/* 创作流节点 → 编排画布栏目映射（SCRIPT / CHARACTER / STORYBOARD） */
const STAGE_COL = { 1: 'script', 2: 'character', 3: 'storyboard' }
function pickStage(i) {
  selectedStage.value = i
  const col = STAGE_COL[i]
  if (col) {
    document.querySelector(`.board-col[data-col="${col}"]`)
      ?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
  }
}

function fillPrompt(text) {
  synopsis.value = text
  document.querySelector('.composer')?.scrollIntoView({ behavior: 'smooth', block: 'center' })
}

function dice() {
  const pool = IDEAS.filter((t) => t !== synopsis.value.trim())
  synopsis.value = pool[Math.floor(Math.random() * pool.length)]
  toast('换了一个灵感，直接生成试试')
}

async function run() {
  if (running.value || submitting.value) return
  const text = synopsis.value.trim()
  if (!text) {
    toast('先写一句你的故事吧')
    return
  }
  const count = parseInt(episodeCount.value, 10)
  const duration = parseInt(episodeDuration.value, 10)
  if (!Number.isFinite(count) || count < 1) {
    toast('集数需为不小于 1 的整数')
    return
  }
  if (!Number.isFinite(duration) || duration < 1) {
    toast('每集时长需为不小于 1 秒的整数')
    return
  }
  submitting.value = true
  try {
    const r = await runWorkflow(text, count, duration)
    const taskId = r.data.taskId
    localStorage.setItem(LAST_TASK_KEY, taskId)
    poll(taskId)
  } catch (err) {
    toast('提交失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

function poll(taskId) {
  if (timer) clearInterval(timer)
  const tick = async () => {
    try {
      const t = await getTask(taskId)
      task.value = t.data
      result.value = t.data.result
      if (['DONE', 'FAILED'].includes(t.data.status)) {
        clearInterval(timer)
        timer = null
      }
    } catch (err) {
      clearInterval(timer)
      timer = null
      toast('任务状态查询失败，请稍后重试')
    }
  }
  // 先立即查一次，避免首次状态等待一个轮询周期
  tick()
  timer = setInterval(tick, 1500)
}

function onKeydown(e) {
  if ((e.metaKey || e.ctrlKey) && e.key === 'Enter') {
    e.preventDefault()
    run()
  }
}

let toastT = null
function toast(msg) {
  let el = document.querySelector('.toast')
  if (!el) return
  document.getElementById('toastText').textContent = msg
  el.classList.add('on')
  clearTimeout(toastT)
  toastT = setTimeout(() => el.classList.remove('on'), 2600)
}

onUnmounted(() => { if (timer) clearInterval(timer) })
</script>

<template>
  <!-- 背景层 -->
  <div class="aurora" aria-hidden="true">
    <span class="blob b1"></span>
    <span class="blob b2"></span>
    <span class="blob b3"></span>
  </div>
  <div class="rings" aria-hidden="true"><i></i><i></i><i></i><i></i><i></i></div>

  <!-- ===== 顶栏 ===== -->
  <header class="topbar">
    <div class="topbar-in">
      <a class="brand" href="#">
        <span class="logo">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="currentColor"><path d="M9 6.5v11a1 1 0 0 0 1.53.85l8.2-5.5a1 1 0 0 0 0-1.7l-8.2-5.5A1 1 0 0 0 9 6.5Z"/></svg>
        </span>
        <span class="brand-txt">
          <b>智影短视频编排平台</b>
          <em>VideoGenAgent</em>
        </span>
      </a>
      <nav class="nav">
        <a :class="{ on: view === 'studio' }" href="javascript:void(0)" @click="switchView('studio')">创作台</a>
        <a :class="{ on: view === 'admin' }" href="javascript:void(0)" @click="switchView('admin')">运营看板</a>
      </nav>
      <div class="top-right">
        <span class="credit">
          <svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor"><path d="M13 2 4.5 13.2h5.3L10 22l8.6-11.4h-5.4L13 2Z"/></svg>
          <span>算力</span><b>{{ (task?.totalTokens ?? 0).toLocaleString('en-US') }}</b>
        </span>
        <button class="icon-btn" aria-label="通知">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M18 8a6 6 0 1 0-12 0c0 7-3 8-3 8h18s-3-1-3-8"/><path d="M13.7 21a2 2 0 0 1-3.4 0"/></svg>
        </button>
        <span class="avatar">豆</span>
      </div>
    </div>
  </header>

  <main class="shell">
    <AdminDashboard v-if="view === 'admin'" />
    <div v-else class="studio-view">
    <!-- ===== Hero / 输入 ===== -->
    <section class="hero">
      <div class="hero-deco" aria-hidden="true">
        <div class="hd hd-l">
          <img src="/assets/k01.jpg" alt="">
          <span class="hd-tag">K 01</span>
          <span class="hd-cap">聚光灯登场</span>
        </div>
        <div class="hd hd-r">
          <img src="/assets/k04.jpg" alt="">
          <span class="hd-tag">K 04</span>
          <span class="hd-cap">布布冲刺</span>
        </div>
      </div>

      <span class="eyebrow">
        <b>AGENT</b>
        <svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor"><path d="m12 2 2.2 6.3L20.5 10l-6.3 2.2L12 18.5l-2.2-6.3L3.5 10l6.3-1.7L12 2Z"/></svg>
        剧本 · 角色 · 分镜 · 关键帧　全流程自动编排
      </span>
      <h1>一句话，<span class="grad">拍出一支片子</span></h1>
      <p class="hero-sub">说出你的故事，<b>智影短视频编排平台</b> 自动拆解剧集大纲、设定角色形象、规划分镜节奏，并逐帧生成画面。</p>

      <div class="composer">
        <textarea v-model="synopsis" id="prompt" spellcheck="false" placeholder="描述你的故事，例如：小猫和小猪在擂台上打架，皮克斯 3D 风格，快节奏对打，结尾和解…" @keydown="onKeydown"></textarea>
        <div class="spec-row">
          <label class="spec-field">
            <span>集数</span>
            <input v-model.number="episodeCount" type="number" min="1" step="1" placeholder="6" />
          </label>
          <label class="spec-field">
            <span>每集时长（秒）</span>
            <input v-model.number="episodeDuration" type="number" min="1" step="1" placeholder="10" />
          </label>
          <span class="spec-total">共 {{ Math.max(0, (episodeCount || 0) * (episodeDuration || 0)) }} 秒</span>
        </div>
        <div class="composer-foot">
          <div class="pills">
            <button class="pill" type="button"><svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><rect x="3" y="6" width="18" height="12" rx="2"/><path d="M8 6v12M16 6v12"/></svg><span>16:9 横屏</span></button>
            <button class="pill" type="button"><svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.2 2"/></svg><span>15s</span></button>
            <button class="pill" type="button"><svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M12 3c4.5 4 7 6.6 7 10a7 7 0 0 1-14 0c0-3.4 2.5-6 7-10Z"/></svg><span>皮克斯 3D</span></button>
            <button class="pill" type="button"><svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><rect x="3" y="5" width="18" height="14" rx="3"/><path d="M8 11h3M8 14h6M15 9h1"/></svg><span>1080P</span></button>
          </div>
          <div class="actions">
            <button class="btn-ghost" type="button" @click="dice">
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M20 11a8 8 0 1 0-2.3 6.3"/><path d="M20 5v6h-6"/></svg>
              <span>换个灵感</span>
            </button>
            <button class="btn-gen" :class="{ busy: busy }" type="button" @click="run">
              <span class="spin-ring"></span>
              <span>{{ submitting ? '提交中…' : running ? '生成中' : isDone ? '重新生成' : '生成视频' }}</span>
              <svg class="arrow" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12h13M13 6l6 6-6 6"/></svg>
            </button>
          </div>
        </div>
      </div>

      <div class="ideas">
        <span class="ideas-lb">灵感</span>
        <button v-for="(c, i) in IDEAS" :key="i" class="chip" type="button" @click="synopsis = c"><i></i><span>{{ c.split('，')[0] }}</span></button>
      </div>
    </section>

    <!-- ===== 工作区 ===== -->
    <section class="workspace" id="workspace">
      <!-- 创作流 -->
      <div class="card">
        <div class="ch">
          <div class="ch-l">
            <span class="ch-ic">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="6" height="6" rx="1.6"/><rect x="15" y="4" width="6" height="6" rx="1.6"/><rect x="9" y="15" width="6" height="6" rx="1.6"/><path d="M6 10v2.4a2 2 0 0 0 2 2h1M18 10v2.4a2 2 0 0 1-2 2h-1"/></svg>
            </span>
            <span class="ch-txt">
              <b>创作流</b>
              <span>Agent 正在编排 6 个环节 · 可点击节点查看详情</span>
            </span>
          </div>
          <span class="status" :class="{ done: isDone, fail: isFailed }">
            <i></i><span>{{ statusText }}</span>
          </span>
        </div>

        <div class="flow-body">
          <div class="flow-line"></div>
          <div class="pipeline">
            <button
              v-for="(s, i) in STAGES"
              :key="s.key"
              class="node"
              :class="[nodeStatuses[i], { selected: selectedStage === i }]"
              type="button"
              @click="pickStage(i)"
            >
              <span class="n-top">
                <span class="n-ic">
                  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.2 2"/></svg>
                </span>
                <span class="n-mark"></span>
              </span>
              <span class="n-t">{{ s.t }}</span>
              <span class="n-en">{{ String(i + 1).padStart(2, '0') }} · {{ s.en }}</span>
            </button>
          </div>
        </div>

        <!-- 阶段面板 -->
        <div class="stage">
          <div class="stage-l">
            <div class="stage-head">
              <span class="stage-dot" :class="nodeStatuses[selectedStage]"></span>
              <span class="stage-title">{{ statusText }} · {{ stageDetail.t }}</span>
              <span class="stage-en">{{ stageDetail.en }}</span>
              <span class="stage-pct">{{ progress }}%</span>
            </div>
            <div class="stage-desc">{{ stageDetail.desc }}</div>
            <div class="bar"><span :style="{ width: progress + '%' }"></span></div>
            <div class="outline">
              <template v-if="stageDetail.shots.length">
                <div v-for="(s, i) in stageDetail.shots" :key="i" class="shot-card">
                  <div class="shot-head">
                    <span class="ol-i">{{ String(s.seq).padStart(2, '0') }}</span>
                    <span class="ol-t">{{ s.title }}</span>
                  </div>
                  <div class="shot-line">画面：{{ s.prompt }}</div>
                  <div v-if="s.dialogue" class="shot-line">台词：{{ s.dialogue }}</div>
                  <div v-if="s.sound" class="shot-line">音效：{{ s.sound }}</div>
                  <div v-if="s.prop" class="shot-line">道具：{{ s.prop }}</div>
                </div>
              </template>
              <template v-else>
                <div v-for="(r, i) in stageDetail.rows" :key="i" class="ol-item">
                  <span class="ol-i">{{ r[0] }}</span>
                  <span class="ol-body"><span class="ol-t">{{ r[1] }}</span></span>
                </div>
                <div v-if="!stageDetail.rows.length" class="ol-item">
                  <span class="ol-i">--</span>
                  <span class="ol-body"><span class="ol-m">提交任务后，这里展示该阶段产物</span></span>
                </div>
              </template>
            </div>
          </div>
          <div class="stage-r">
            <div class="sr-head"><span>分镜节奏 · {{ storyboards.length }} 镜</span><span class="sr-tag">BEAT</span></div>
            <div class="beat">
              <span v-for="(h, i) in [34, 62, 48, 84, 40, 70, 52, 90]" :key="i" :class="{ hot: h > 75 }" :style="`--h:${h}%;animation-delay:${i * 55}ms`"></span>
            </div>
            <div class="beat-lb">
              <span v-for="n in 8" :key="n">{{ String(n).padStart(2, '0') }}</span>
            </div>
            <div class="sr-foot">
              <span><i class="lg-fast"></i>快切</span>
              <span><i class="lg-slow"></i>慢镜</span>
              <span class="sr-note">AGENT AUTO</span>
            </div>
          </div>
        </div>

      </div>

      <!-- ===== 编排画布：剧集解构 / 角色三视图 / 分镜台词 ===== -->
      <section class="board" id="board">
        <div class="board-head">
          <div class="bh-l">
            <span class="bh-ic">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="7" rx="1.6"/><rect x="14" y="3" width="7" height="7" rx="1.6"/><rect x="3" y="14" width="7" height="7" rx="1.6"/><rect x="14" y="14" width="7" height="7" rx="1.6"/></svg>
            </span>
            <span class="bh-txt">
              <b>编排画布</b>
              <span>剧集解构 · 角色三视图 · 分镜台词</span>
            </span>
          </div>
          <span class="bh-count">{{ episodes.length }} 集 · {{ characters.length }} 角色 · {{ storyboards.length }} 镜</span>
        </div>

        <div class="board-grid">
          <!-- 01 剧集解构 -->
          <div class="board-col" :class="{ active: selectedStage === 1 }" data-col="script">
            <div class="col-head">
              <span class="col-no">01</span>
              <span class="col-txt"><b>剧集解构</b><em>SCRIPT</em></span>
            </div>
            <div class="ep-list">
              <div v-for="(e, i) in episodes" :key="i" class="ep-card">
                <div class="ep-head">
                  <span class="ep-no">EP {{ String(i + 1).padStart(2, '0') }}</span>
                  <div class="ep-title">{{ e.title || ('第' + (i + 1) + '集') }}</div>
                </div>
                <div class="ep-line" v-if="e.hook"><span>钩子</span><p>{{ e.hook }}</p></div>
                <div class="ep-line" v-if="e.conflict"><span>冲突</span><p>{{ e.conflict }}</p></div>
                <div class="ep-line" v-if="e.cliffhanger"><span>悬念</span><p>{{ e.cliffhanger }}</p></div>
                <div class="ep-line" v-if="e.reversal"><span>反转</span><p>{{ e.reversal }}</p></div>
              </div>
              <div v-if="!episodes.length" class="board-empty">等待剧集解构…</div>
            </div>
          </div>

          <!-- 02 角色三视图 -->
          <div class="board-col" :class="{ active: selectedStage === 2 }" data-col="character">
            <div class="col-head">
              <span class="col-no">02</span>
              <span class="col-txt"><b>角色三视图</b><em>CHARACTER</em></span>
            </div>
            <div class="ch-list">
              <div v-for="(c, i) in characters" :key="i" class="ch-card">
                <div class="ch-name">{{ c.name || ('角色 ' + (i + 1)) }}</div>
                <div class="ch-profile" v-if="c.profile">{{ c.profile }}</div>
                <div class="app-grid">
                  <div v-if="c.appearance?.front"><span>正面</span><p>{{ c.appearance.front }}</p></div>
                  <div v-if="c.appearance?.side"><span>侧面</span><p>{{ c.appearance.side }}</p></div>
                  <div v-if="c.appearance?.back"><span>背面</span><p>{{ c.appearance.back }}</p></div>
                  <div v-if="c.appearance?.outfit"><span>服饰</span><p>{{ c.appearance.outfit }}</p></div>
                  <div v-if="c.appearance?.color"><span>配色</span><p>{{ c.appearance.color }}</p></div>
                </div>
              </div>
              <div v-if="!characters.length" class="board-empty">等待角色设定…</div>
            </div>
          </div>

          <!-- 03 分镜台词 -->
          <div class="board-col" :class="{ active: selectedStage === 3 }" data-col="storyboard">
            <div class="col-head">
              <span class="col-no">03</span>
              <span class="col-txt"><b>分镜台词</b><em>STORYBOARD</em></span>
            </div>
            <div class="beat-list">
              <div v-for="g in shotGroups" :key="g.episodeNo" class="beat-group">
                <div class="group-title">第{{ g.episodeNo }}集分镜台词</div>
                <div v-for="s in g.shots" :key="s.seq" class="shot-card board-shot">
                  <div class="shot-head">
                    <span class="shot-no">镜号{{ s.seq }}</span>
                    <span class="shot-meta">{{ s.shotType || '中景' }} · {{ s.duration || '3s' }}</span>
                  </div>
                  <div class="shot-line" v-if="s.scene"><span>场景</span><p>{{ s.scene }}</p></div>
                  <div class="shot-line" v-if="s.role"><span>角色</span><p>{{ s.role }}</p></div>
                  <div class="shot-line" v-if="s.prompt"><span>画面</span><p>{{ s.prompt }}</p></div>
                  <div class="shot-line" v-if="s.dialogue"><span>台词</span><p>{{ s.dialogue }}</p></div>
                  <div class="shot-line" v-if="s.sound"><span>音效</span><p>{{ s.sound }}</p></div>
                  <div class="shot-line" v-if="s.prop && s.prop !== '无'"><span>道具</span><p>{{ s.prop }}</p></div>
                </div>
              </div>
              <div v-if="!shotGroups.length" class="board-empty">等待分镜规划…</div>
            </div>
          </div>
        </div>
      </section>

      <!-- 关键帧预览 -->
      <div class="card">
        <div class="frames-head" id="frames">
          <b>关键帧预览<em>KEYFRAMES</em></b>
          <a href="#gallery">浏览更多成片
            <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 6l6 6-6 6"/></svg>
          </a>
        </div>
        <div class="frames">
          <div v-for="(f, i) in frames" :key="i" class="frame">
            <span class="f-tag">{{ f.tag }}</span>
            <img :src="f.src" :alt="f.cap" loading="lazy" />
            <span class="f-cap">{{ f.cap }}</span>
          </div>
        </div>
      </div>

      <!-- 推理轨迹 -->
      <TrajectoryPanel :task="task" />
    </section>

    <!-- ===== 作品库 ===== -->
    <section class="library" id="library">
      <div class="g-head">
        <div>
          <h2><i></i><span>作品库</span></h2>
          <p>已生成的全部项目，点击卡片查看大纲、角色与分镜</p>
        </div>
        <span class="lib-count">{{ projects.length }} 个项目</span>
      </div>
      <div v-if="projects.length" class="lib-grid">
        <article v-for="p in projects" :key="p.id" class="lib-card" @click="openProject(p.id)">
          <div class="lib-top">
            <h3>{{ p.title || ('项目 ' + p.id) }}</h3>
            <span class="lib-status" :class="statusClass(p.status)">{{ statusTextOf(p.status) }}</span>
          </div>
          <p class="lib-syn">{{ p.synopsis || '—' }}</p>
          <div class="lib-meta">
            <span>{{ p.episodeCount || 1 }} 集 · 每集 {{ p.episodeDuration || 10 }} 秒</span>
            <span>角色 {{ p.characterCount ?? 0 }} · 分镜 {{ p.storyboardCount ?? 0 }}</span>
          </div>
        </article>
      </div>
      <div v-else class="lib-empty">暂无历史项目，在上方输入梗概并生成第一部作品</div>
    </section>

    <!-- ===== 灵感成片 ===== -->
    <section class="gallery" id="gallery">
      <div class="g-head">
        <div>
          <h2><i></i><span>灵感成片</span></h2>
          <p>看看 Agent 用一句话生成的短片，点一下就能把提示词装进创作台</p>
        </div>
        <a class="g-more" href="#library">进入作品库
          <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 6l6 6-6 6"/></svg>
        </a>
      </div>
      <div class="g-grid">
        <article v-for="(g, i) in GALLERY" :key="i" class="g-card" @click="fillPrompt(g.prompt)">
          <span class="g-badge">
            <svg width="10" height="10" viewBox="0 0 24 24" fill="currentColor"><path d="m12 2 2.2 6.3L20.5 10l-6.3 2.2L12 18.5l-2.2-6.3L3.5 10l6.3-1.7L12 2Z"/></svg>
            Agent 生成
          </span>
          <img :src="g.img" :alt="g.title" loading="lazy" />
          <span class="mask"></span>
          <span class="g-play">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor"><path d="M9 6.5v11a1 1 0 0 0 1.53.85l8.2-5.5a1 1 0 0 0 0-1.7l-8.2-5.5A1 1 0 0 0 9 6.5Z"/></svg>
          </span>
          <div class="g-meta">
            <div><h3>{{ g.title }}</h3><p>{{ g.meta }}</p></div>
            <span class="g-dur">{{ g.dur }}</span>
          </div>
        </article>
      </div>
    </section>

    <div class="foot"><i></i><span>VideoGenAgent · 智影短视频编排平台 · 创作台演示</span><i></i></div>
    </div>
  </main>

  <div class="toast" id="toast"><i></i><span id="toastText">已开始生成</span></div>
</template>
