<script setup>
import { computed } from 'vue'

const props = defineProps({
  task: { type: Object, default: null }
})

const STATUS_TEXT = {
  QUEUED: '排队中',
  DECOMPOSING: '解构中',
  DESIGNING: '角色中',
  STORYBOARDING: '分镜中',
  IMAGING: '关键帧',
  VIDEOING: '合成中',
  DONE: '已完成',
  FAILED: '失败'
}

const PHASE_META = {
  THOUGHT: { label: '思考', cls: 't-think' },
  ACTION: { label: '行动', cls: 't-act' },
  OBSERVATION: { label: '观察', cls: 't-obs' },
  REFLECTION: { label: '反思', cls: 't-ref' }
}

const entries = computed(() => props.task?.trajectory || [])
const statusText = computed(() => (props.task ? STATUS_TEXT[props.task.status] || props.task.status : '待运行'))
const isDone = computed(() => props.task?.status === 'DONE')
const isFailed = computed(() => props.task?.status === 'FAILED')

const phaseOf = (phase) => PHASE_META[phase] || { label: phase || '—', cls: 't-think' }

function formatMs(ms) {
  if (!ms) return '0ms'
  return ms < 1000 ? `${ms}ms` : `${(ms / 1000).toFixed(1)}s`
}

function hasArgs(args) { return args && Object.keys(args).length > 0 }

function labelOf(item) {
  if (item == null) return '—'
  if (typeof item !== 'object') return String(item)
  return item.name || item.title || item.prompt || item.action || Object.keys(item)[0] || '对象'
}

function summarize(obj) {
  if (obj == null) return '—'
  if (typeof obj === 'string') return obj.length > 120 ? obj.slice(0, 120) + '…' : obj
  if (Array.isArray(obj)) {
    const parts = obj.slice(0, 3).map((item) => String(labelOf(item)))
    return `数组 ${obj.length} 项：${parts.join('、')}${obj.length > 3 ? ' …' : ''}`
  }
  if (typeof obj === 'object') {
    const keys = Object.keys(obj)
    return `对象 { ${keys.slice(0, 4).join(', ')}${keys.length > 4 ? ' …' : ''} }`
  }
  return String(obj)
}

const argEntries = (args) => Object.entries(args || {})
</script>

<template>
  <aside class="card trace">
    <div class="ch">
      <div class="ch-l">
        <span class="ch-ic">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3a4 4 0 0 1 4 4v.4A3.6 3.6 0 0 1 19 11v1a3.5 3.5 0 0 1-2 3.2V17a4 4 0 0 1-4 4h-1a4 4 0 0 1-4-4v-1.8A3.5 3.5 0 0 1 6 12v-1a3.6 3.6 0 0 1 3-3.6V7a4 4 0 0 1 3-4Z"/><path d="M12 8v4"/></svg>
        </span>
        <span class="ch-txt"><b>推理轨迹</b><span>每一步思考与工具调用</span></span>
      </div>
      <span class="status trace-status" :class="{ done: isDone, fail: isFailed }">
        <i></i><span>{{ statusText }}</span>
      </span>
    </div>

    <div class="stats">
      <div class="stat"><b>{{ task?.toolCalls || 0 }}</b><span>工具调用</span></div>
      <div class="stat"><b>{{ (task?.totalTokens || 0).toLocaleString('en-US') }}</b><span>Token</span></div>
      <div class="stat"><b>{{ formatMs(task?.elapsedMs) }}</b><span>总耗时</span></div>
    </div>

    <div class="tl-wrap">
      <div class="tl">
        <div v-if="!entries.length" class="trace-empty">提交任务后，这里展示 Agent 的思考 / 行动 / 观察 / 反思轨迹与用量。</div>
        <div v-for="e in entries" :key="e.step" class="ev" :class="phaseOf(e.phase).cls">
          <div class="ev-h">
            <span class="ev-i">#{{ e.step }}</span>
            <span class="ev-k">{{ phaseOf(e.phase).label }}</span>
            <span v-if="e.toolName" class="ev-tool">{{ e.toolName }}</span>
          </div>
          <p v-if="e.note" class="ev-p">{{ e.note }}</p>
          <div v-if="hasArgs(e.args)" class="args">
            <span v-for="[k, v] in argEntries(e.args)" :key="k">
              <b>{{ k }}</b><em>:</em><span>{{ summarize(v) }}</span>
            </span>
          </div>
          <div v-if="e.observation != null" class="ev-obs">{{ summarize(e.observation) }}</div>
          <div v-if="e.usage && e.usage.totalTokens" class="ev-usage">
            {{ e.usage.model }} · 输入 {{ e.usage.promptTokens }} / 输出 {{ e.usage.completionTokens }} · 共 {{ e.usage.totalTokens }} tokens · {{ e.usage.elapsedMs }}ms
          </div>
        </div>
      </div>
    </div>
  </aside>
</template>
