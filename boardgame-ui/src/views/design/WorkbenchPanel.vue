<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

import {
  runSim, runSweep, validateGame,
  type BalanceFlag, type MechanismDetail, type RemixResponse, type RunResponse, type SampleEntry, type SweepResponse,
} from '@/api/design'
import { saveDraft } from '@/api/designer'
import { serializeDraftContent, type SchemeSnapshot, type WorkbenchDraftState } from './draftContent'
import { gameOverview, humanizeMetrics, humanizeSourceLabel, rubricLabel, simLabel } from './designLabels'
import { PRESETS } from './presets'
import SimChart from './SimChart.vue'
import { flatMetrics, mergeCharts, resultMetric, runCharts, sweepChart } from './simCharts'

const props = defineProps<{
  samples: SampleEntry[]
  mechanisms?: MechanismDetail[]
  draft?: RemixResponse | null
  /** 从「我的草稿」载入的整页状态；与 draft（重组草案）互斥，优先载入者清空另一个 */
  loadedDraft?: WorkbenchDraftState | null
}>()
const emit = defineEmits<{ 'draft-saved': [] }>()

const presetKey = ref('')
const gameText = ref('')
const configText = ref('')
const busy = ref(false)

/* ---- 人话优先：模拟配置表单（表单 ↔ configText 双向同步，底层文本不变） ---- */
const showRawEditors = ref(false)
const simKind = ref('economy')
const simRuns = ref(1000)
const simSeed = ref(42)
const SIM_KINDS = ['economy', 'conflict', 'dice', 'cards', 'scoring', 'hand'] as const

/** 从 configText 读 seed/runs/sim（正则取值，写不进去就用默认值） */
function readSimForm(text: string): void {
  simKind.value = text.match(/^\s*sim:\s*(\w+)/m)?.[1] ?? 'economy'
  simRuns.value = Number(text.match(/^\s*runs:\s*(\d+)/m)?.[1] ?? 1000)
  simSeed.value = Number(text.match(/^\s*seed:\s*(\d+)/m)?.[1] ?? 42)
}

/** 表单改 → 写回 configText 的对应行；其余内容（game/from/overrides）原样保留 */
function writeSimForm(): void {
  let text = configText.value
  const setLine = (key: string, value: string): void => {
    const re = new RegExp(`^(\\s*)${key}:\\s*.*$`, 'm')
    if (re.test(text)) text = text.replace(re, `$1${key}: ${value}`)
    else text = `${text.trimEnd()}\n${key}: ${value}`
  }
  setLine('sim', simKind.value)
  setLine('runs', String(Math.max(1, simRuns.value || 1)))
  setLine('seed', String(simSeed.value || 0))
  configText.value = text
}

/** game.yaml 的人话概览 */
const overview = computed(() => gameOverview(gameText.value, props.mechanisms ?? []))

const validateResult = ref<{ ok: boolean; errors: string[] } | null>(null)
const runResult = ref<RunResponse | null>(null)
const sweepResult = ref<SweepResponse | null>(null)

/** 当前草稿身份：id 为 null 即新建；便签墙原样带回，避免整页保存覆盖便签 */
const draftId = ref<number | null>(null)
const draftName = ref('')
const sourceLabel = ref('手动编辑')
const board = ref<WorkbenchDraftState['board']>([])
const savingDraft = ref(false)

/** 多方案对比：每次运行/扫描后可把当前结果连同配置、图表、红旗存为一条快照 */
const schemes = ref<SchemeSnapshot[]>([])
const compareName = ref('')

const selectedPreset = computed(() => PRESETS.find((p) => p.key === presetKey.value))
const runChartModels = computed(() => (runResult.value ? runCharts(runResult.value.result) : []))
const sweepChartModel = computed(() => (sweepResult.value ? sweepChart(sweepResult.value.rows) : null))
const flagsToShow = computed<BalanceFlag[]>(() => runResult.value?.flags ?? sweepResult.value?.flags ?? [])
const compareChart = computed(() => mergeCharts(schemes.value.map(s => ({ name: s.name, chart: s.chart }))))
const compareMetricKeys = computed(() => {
  const keys = new Set<string>()
  for (const s of schemes.value) for (const k of Object.keys(s.metrics)) keys.add(k)
  return [...keys].slice(0, 14)
})

/** 缺省草稿名：优先取 game.yaml 的 meta.key，再退化为时间戳 */
function defaultDraftName(text: string): string {
  const m = text.match(/^\s*key:\s*(.+)$/m)
  const key = m?.[1]?.trim()
  if (key) return key
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `模拟草案 ${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())} ${pad(d.getHours())}${pad(d.getMinutes())}`
}

watch(presetKey, (key) => {
  const preset = PRESETS.find((p) => p.key === key)
  if (!preset) return
  const sample = props.samples.find((s) => s.key === preset.sampleKey)
  gameText.value = sample?.text ?? ''
  configText.value = preset.configText
  // 预置是一份新的起点，解除与旧草稿的绑定，避免整页保存覆盖到别的草稿
  draftId.value = null
  draftName.value = defaultDraftName(gameText.value)
  sourceLabel.value = `预置：${preset.label}`
  validateResult.value = null
  runResult.value = null
  sweepResult.value = null
  schemes.value = []
})

/** 标签重组草案送达 → 填充双编辑器并清掉上一次的结果（无状态，仅内存） */
watch(() => props.draft, (d) => {
  if (!d) return
  presetKey.value = ''
  gameText.value = d.text
  configText.value = d.configText
  draftId.value = null
  draftName.value = defaultDraftName(d.text)
  sourceLabel.value = `关键词重组：${d.templateLabel}`
  validateResult.value = null
  runResult.value = null
  sweepResult.value = null
  schemes.value = []
}, { immediate: true })

/** 云端草稿整页送达 → 还原双编辑器、报告与草稿身份，可继续编辑后再存 */
watch(() => props.loadedDraft, (state) => {
  if (!state) return
  presetKey.value = ''
  gameText.value = state.gameText
  configText.value = state.simConfig
  draftId.value = state.id
  draftName.value = state.name
  sourceLabel.value = state.sourceLabel
  board.value = [...state.board]
  validateResult.value = null
  runResult.value = state.run ?? null
  sweepResult.value = state.sweep ?? null
  schemes.value = [...(state.comparison ?? [])]
}, { immediate: true })

/** configText 每次被替换（载入草稿/预置/重组）都重新读表单值 */
watch(configText, (v) => readSimForm(v), { immediate: true })

/** 用户改动 game.yaml 后不再把编辑器内容标为模板草案 */
const draftOrigin = computed(() => props.draft && gameText.value === props.draft.text ? props.draft : null)

/** 结果标量（number/string/boolean）→ | 指标 | 值 | 表格；复杂值留给 md 的 yaml 块；key 翻译成中文 */
const runScalars = computed(() => {
  if (!runResult.value) return []
  const scalars = Object.entries(runResult.value.result).filter(
    ([, v]) => typeof v === 'number' || typeof v === 'string' || typeof v === 'boolean',
  ) as Array<[string, number | string]>
  return humanizeMetrics(scalars)
})

function errMsg(e: unknown): string {
  const resp = (e as { response?: { data?: { error?: string } } })?.response
  return resp?.data?.error ?? (e as Error).message
}

/** 浏览器端下载（服务端不落盘）：Blob + 临时 <a download> */
function download(content: string, filename: string, type: string) {
  const url = URL.createObjectURL(new Blob([content], { type }))
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}

async function doValidate() {
  busy.value = true
  try {
    validateResult.value = await validateGame(gameText.value)
  } catch (e) {
    ElMessage.error(errMsg(e))
  } finally {
    busy.value = false
  }
}

async function doRun() {
  busy.value = true
  try {
    sweepResult.value = null
    runResult.value = await runSim({ gameText: gameText.value, configText: configText.value })
  } catch (e) {
    ElMessage.error(errMsg(e))
  } finally {
    busy.value = false
  }
}

async function doSweep() {
  busy.value = true
  try {
    runResult.value = null
    sweepResult.value = await runSweep({ gameText: gameText.value, configText: configText.value })
  } catch (e) {
    ElMessage.error(errMsg(e))
  } finally {
    busy.value = false
  }
}

/** 当前结果 → 一条对比快照；指标扁平化后跨方案并排比较 */
function addScheme(): void {
  const sweep = sweepResult.value
  const run = runResult.value
  if (!sweep && !run) {
    ElMessage.warning('先运行模拟或参数扫描，再加入对比')
    return
  }
  const kind = sweep ? 'sweep' : 'run'
  const source = sweep ?? run!
  const sourceResult = sweep ? (sweep.rows[0]?.result ?? {}) : run!.result
  const metrics: Record<string, number | string> = sweep
    ? (() => {
      const values = sweep.rows.map(r => resultMetric(r.result))
      const finite = values.filter((v): v is { key: string; value: number } => v !== null)
      const key = finite[0]?.key ?? 'value'
      const nums = finite.map(v => v.value)
      return {
        '扫描点数': sweep.rows.length,
        [`首值·${key}`]: nums[0] ?? 0,
        [`末值·${key}`]: nums[nums.length - 1] ?? 0,
        [`最小·${key}`]: nums.length ? Math.min(...nums) : 0,
        [`最大·${key}`]: nums.length ? Math.max(...nums) : 0,
      }
    })()
    : Object.fromEntries(flatMetrics(sourceResult).slice(0, 14).map(m => [m.key, m.value]))
  const chart = sweep ? sweepChartModel.value : (runChartModels.value[0] ?? null)
  const idx = schemes.value.length + 1
  const name = compareName.value.trim() || `方案 ${idx}`
  schemes.value = [...schemes.value, {
    id: `${Date.now()}-${idx}`,
    name,
    kind,
    configText: configText.value,
    metrics,
    chart,
    flags: source.flags ?? [],
    createdAt: new Date().toISOString(),
  }]
  compareName.value = ''
  ElMessage.success(`已加入对比：${name}`)
}

function removeScheme(id: string): void {
  schemes.value = schemes.value.filter(s => s.id !== id)
}

/**
 * 整页保存：双编辑器 + 当前报告 + 来源 + 便签墙一次落库。
 * 报告回流复用同一入口——只需带上已生成的 run/sweep 报告再存草稿，无需手动复制。
 */
async function saveDraftPage(): Promise<void> {
  if (savingDraft.value) return
  if (!gameText.value.trim()) {
    ElMessage.warning('先填写 game.yaml 再存草稿')
    return
  }
  const name = draftName.value.trim() || defaultDraftName(gameText.value)
  savingDraft.value = true
  try {
    const now = new Date().toISOString()
    const id = await saveDraft({
      id: draftId.value,
      name,
      gameText: gameText.value,
      configText: serializeDraftContent({
        board: board.value,
        workbench: {
          simConfig: configText.value,
          sourceLabel: sourceLabel.value,
          run: runResult.value ? { ...runResult.value, savedAt: now } : null,
          sweep: sweepResult.value ? { ...sweepResult.value, savedAt: now } : null,
          comparison: schemes.value,
        },
      }),
    })
    draftId.value = id
    draftName.value = name
    emit('draft-saved')
    ElMessage.success(`已存为草稿「${name}」`)
  } catch (e) {
    ElMessage.error((e as Error).message || '存草稿失败')
  } finally {
    savingDraft.value = false
  }
}
</script>

<template>
  <div class="workbench-panel">
    <div class="preset-row">
      <el-select v-model="presetKey" class="preset-select" placeholder="选择预置（样本 + 模拟配置）" clearable style="width: 320px">
        <el-option v-for="p in PRESETS" :key="p.key" :label="p.label" :value="p.key" />
      </el-select>
      <span v-if="selectedPreset?.demo" class="demo-warn">演示数据，非样本数值——不构成样本平衡证据</span>
    </div>

    <div class="draft-bar">
      <el-input v-model="draftName" class="draft-name" placeholder="草稿名称（留空自动取 game key）" maxlength="100" />
      <span class="draft-source">来源：{{ humanizeSourceLabel(sourceLabel) }}</span>
      <span v-if="draftId" class="draft-bound">草稿 #{{ draftId }} · 保存将更新此草稿</span>
      <span v-else class="draft-bound new">尚未保存</span>
      <button class="btn btn-primary" :disabled="busy || savingDraft" @click="saveDraftPage">
        {{ savingDraft ? '保存中…' : (draftId ? '整页保存' : '存为草稿') }}
      </button>
    </div>

    <div v-if="loadedDraft" class="draft-origin">
      <div class="draft-origin-title">
        已从草稿「{{ loadedDraft.name }}」载入 · {{ humanizeSourceLabel(loadedDraft.sourceLabel) }}（可继续编辑并整页保存）
      </div>
    </div>

    <div v-if="draftOrigin" class="draft-origin">
      <div class="draft-origin-title">
        来自「关键词重组」的草案 · 数值模板：{{ draftOrigin.templateLabel }} · {{ draftOrigin.templateName }}（起点，非平衡结论）
      </div>
      <div class="draft-origin-meta">
        <span>命中机制：</span>
        <el-tag v-for="m in draftOrigin.matched" :key="m.key" size="small">{{ m.name }}</el-tag>
        <span>模拟配置已就绪，可直接校验或运行</span>
      </div>
    </div>

    <div class="design-summary">
      <div class="summary-title">{{ overview.name || '当前设计' }} · 设计概览</div>
      <div class="summary-grid">
        <div class="summary-item"><span class="summary-k">适合人数</span><span class="summary-v">{{ overview.players || '待定' }}</span></div>
        <div class="summary-item"><span class="summary-k">单局时长</span><span class="summary-v">{{ overview.duration || '待定' }}</span></div>
        <div class="summary-item"><span class="summary-k">用到的机制</span><span class="summary-v">{{ overview.mechanisms.join('、') || '待定' }}</span></div>
        <div class="summary-item"><span class="summary-k">回合流程</span><span class="summary-v">{{ overview.phases.join(' → ') || '待补充' }}</span></div>
      </div>
    </div>

    <div class="sim-form">
      <div class="sim-form-title">模拟设置</div>
      <div class="sim-form-row">
        <label class="sim-field">
          <span>模拟内容</span>
          <select v-model="simKind" @change="writeSimForm">
            <option v-for="k in SIM_KINDS" :key="k" :value="k">{{ simLabel(k) }}</option>
          </select>
        </label>
        <label class="sim-field">
          <span>模拟次数</span>
          <input v-model.number="simRuns" type="number" min="1" max="100000" step="100" @change="writeSimForm" />
        </label>
        <label class="sim-field">
          <span>随机种子</span>
          <input v-model.number="simSeed" type="number" @change="writeSimForm" />
        </label>
      </div>
      <p class="sim-form-hint">次数越多结果越稳定，但耗时更长；同一种子会得到相同结果，方便复现。</p>
    </div>

    <div class="raw-toggle">
      <button class="link-btn" type="button" @click="showRawEditors = !showRawEditors">
        {{ showRawEditors ? '收起高级设置' : '高级：直接编辑设计内容' }}
      </button>
    </div>
    <div v-show="showRawEditors" class="editors">
      <label class="editor">
        <span class="editor-label">游戏设计（原文）</span>
        <textarea v-model="gameText" class="yaml-area" rows="14" spellcheck="false" />
      </label>
      <label class="editor">
        <span class="editor-label">模拟设置（原文）</span>
        <textarea v-model="configText" class="yaml-area" rows="14" spellcheck="false" />
      </label>
    </div>

    <div class="actions">
      <button class="btn btn-ghost" :disabled="busy" @click="doValidate">校验文档</button>
      <button class="btn btn-primary" :disabled="busy" @click="doRun">运行模拟</button>
      <button class="btn btn-ghost" :disabled="busy" @click="doSweep">参数扫描</button>
    </div>

    <div v-if="validateResult" class="validate-result">
      <p v-if="validateResult.ok" class="ok">校验通过</p>
      <ul v-else class="errors">
        <li v-for="(e, i) in validateResult.errors" :key="i">{{ e }}</li>
      </ul>
    </div>

    <div v-if="flagsToShow.length" class="flag-list">
      <div class="flag-title">平衡红旗 · 自动提示（不替代人工评审）</div>
      <div v-for="f in flagsToShow" :key="f.title" class="flag" :class="f.level">
        <span class="flag-level">{{ f.level === 'red' ? '高' : '中' }}</span>
        <strong>{{ f.title }}</strong>
        <span>{{ f.detail }}</span>
        <em v-if="f.rubric">检查项：{{ rubricLabel(f.rubric) }}</em>
      </div>
    </div>

    <div v-if="runResult || sweepResult" class="compare-bar">
      <input v-model="compareName" class="compare-name" placeholder="方案名称（留空自动编号）" maxlength="40" />
      <button class="btn btn-ghost btn-sm" @click="addScheme">加入对比</button>
      <span class="compare-hint">可改配置再跑一次，把多份报告并排比较（随草稿保存）</span>
    </div>

    <div v-if="runResult" class="run-result">
      <table class="result-table">
        <thead>
          <tr><th>指标</th><th>值</th></tr>
        </thead>
        <tbody>
          <tr v-for="[k, v] in runScalars" :key="k"><td>{{ k }}</td><td>{{ v }}</td></tr>
        </tbody>
      </table>
      <SimChart v-for="chart in runChartModels" :key="chart.id" :model="chart" />
      <details class="report-fold">
        <summary>查看完整报告</summary>
        <pre class="report-md">{{ runResult.md }}</pre>
      </details>
      <div class="downloads">
        <button class="btn btn-primary btn-sm" :disabled="savingDraft" @click="saveDraftPage">报告回流草稿</button>
        <button class="btn btn-ghost btn-sm" @click="download(runResult!.md, 'design-report.md', 'text/markdown;charset=utf-8')">下载 md</button>
        <button class="btn btn-ghost btn-sm" @click="download(runResult!.json, 'design-report.json', 'application/json;charset=utf-8')">下载 json</button>
      </div>
    </div>

    <div v-if="sweepResult" class="sweep-result">
      <SimChart v-if="sweepChartModel" :model="sweepChartModel" />
      <details class="report-fold">
        <summary>查看完整报告</summary>
        <pre class="report-md">{{ sweepResult.md }}</pre>
      </details>
      <div class="downloads">
        <button class="btn btn-primary btn-sm" :disabled="savingDraft" @click="saveDraftPage">报告回流草稿</button>
        <button class="btn btn-ghost btn-sm" @click="download(sweepResult!.md, 'design-sweep.md', 'text/markdown;charset=utf-8')">下载 md</button>
        <button class="btn btn-ghost btn-sm" @click="download(sweepResult!.json, 'design-sweep.json', 'application/json;charset=utf-8')">下载 json</button>
      </div>
    </div>

    <div v-if="schemes.length" class="compare-panel">
      <div class="compare-head">
        <h4>多方案对比（{{ schemes.length }}）</h4>
        <button class="btn btn-ghost btn-sm" @click="schemes = []">清空对比</button>
      </div>
      <SimChart v-if="compareChart" :model="compareChart" />
      <div class="compare-scroll">
        <table class="compare-table">
          <thead>
            <tr><th>指标</th><th v-for="s in schemes" :key="s.id">{{ s.name }}</th></tr>
          </thead>
          <tbody>
            <tr v-for="k in compareMetricKeys" :key="k">
              <td>{{ k }}</td>
              <td v-for="s in schemes" :key="`${s.id}-${k}`">{{ s.metrics[k] ?? '—' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="scheme-list">
        <div v-for="s in schemes" :key="s.id" class="scheme-chip">
          <strong>{{ s.name }}</strong>
          <span>{{ s.kind === 'sweep' ? '参数扫描' : '单次模拟' }}</span>
          <span v-if="s.flags.length" class="scheme-flags">{{ s.flags.length }} 项红旗</span>
          <button class="link-btn" @click="removeScheme(s.id)">移除</button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.preset-row {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}
.demo-warn {
  color: var(--color-primary);
  background: var(--accent-soft);
  border: 1px solid var(--color-primary);
  border-radius: var(--radius);
  padding: 4px 12px;
  font-size: 13px;
}
.draft-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 10px 12px;
  margin-bottom: 14px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-2);
}
.draft-name { width: 260px; max-width: 100%; }
.draft-source { color: var(--muted); font-size: 12px; }
.draft-bound { color: var(--color-primary); font-size: 12px; }
.draft-bound.new { color: var(--muted); }
.draft-bar .btn { margin-left: auto; }
.draft-origin {
  border: 1px solid var(--line);
  border-left: 3px solid var(--color-primary);
  border-radius: var(--radius);
  background: var(--surface-2);
  padding: 10px 14px;
  margin-bottom: 14px;
  font-size: 13px;
}
.draft-origin-title { font-weight: 600; margin-bottom: 6px; }
.draft-origin-meta { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; color: var(--muted); }
.editors {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
}
.editor-label {
  display: block;
  color: var(--muted);
  font-size: 12px;
  margin-bottom: 6px;
}
.yaml-area {
  width: 100%;
  box-sizing: border-box;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  padding: 10px 12px;
  font-family: Consolas, 'Courier New', monospace;
  font-size: 13px;
  line-height: 1.6;
  color: var(--ink);
  resize: vertical;
}
.yaml-area:focus {
  outline: 2px solid var(--color-primary);
  outline-offset: -1px;
}
.actions {
  display: flex;
  gap: 10px;
  margin: 14px 0;
}
.btn {
  border: 1px solid transparent;
  border-radius: var(--radius);
  padding: 8px 18px;
  font-size: 14px;
  cursor: pointer;
}
.btn-primary {
  background: var(--color-primary);
  color: #fff;
}
.btn-ghost {
  border-color: var(--line);
  color: var(--ink);
  background: var(--surface-2);
}
.btn-ghost:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
}
.btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.btn-sm {
  padding: 4px 12px;
  font-size: 13px;
}
.validate-result .ok {
  color: var(--ok);
}
.validate-result .errors {
  color: var(--color-primary);
  margin: 0;
  padding-left: 18px;
  line-height: 1.8;
}
.result-table {
  border-collapse: collapse;
  margin-bottom: 12px;
}
.result-table th,
.result-table td {
  border: 1px solid var(--line);
  padding: 5px 14px;
  font-size: 13px;
  text-align: left;
}
.result-table th {
  color: var(--muted);
  font-weight: 600;
}
.report-md {
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-1);
  padding: 12px 14px;
  font-family: Consolas, 'Courier New', monospace;
  font-size: 12.5px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 420px;
  overflow: auto;
}
.downloads {
  display: flex;
  gap: 10px;
  margin-top: 10px;
}
.flag-list {
  border: 1px solid var(--line);
  border-left: 3px solid var(--color-primary);
  border-radius: var(--radius);
  background: var(--surface-2);
  padding: 10px 14px;
  margin: 14px 0;
}
.flag-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 8px;
}
.flag {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 13px;
  line-height: 1.7;
}
.flag + .flag { border-top: 1px dashed var(--line); padding-top: 6px; margin-top: 6px; }
.flag-level {
  border-radius: 4px;
  padding: 0 6px;
  font-size: 12px;
  font-weight: 600;
  background: var(--accent-soft);
  color: var(--color-primary);
}
.flag.amber .flag-level { background: var(--ok-soft); color: var(--ok); }
.flag em { color: var(--muted); font-size: 12px; font-style: normal; }
.compare-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin: 14px 0 0;
}
.compare-name {
  width: 220px;
  max-width: 100%;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-1);
  color: var(--ink);
  padding: 6px 10px;
  font-size: 13px;
}
.compare-hint { color: var(--muted); font-size: 12px; }
.compare-panel {
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-1);
  padding: 12px 14px;
  margin-top: 18px;
}
.compare-head { display: flex; align-items: center; justify-content: space-between; }
.compare-head h4 { margin: 0 0 6px; font-size: 14px; }
.compare-scroll { overflow-x: auto; }
.compare-table { border-collapse: collapse; width: 100%; font-size: 13px; }
.compare-table th,
.compare-table td {
  border: 1px solid var(--line);
  padding: 5px 10px;
  text-align: left;
  white-space: nowrap;
}
.compare-table th { color: var(--muted); font-weight: 600; }
.scheme-list { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 10px; }
.scheme-chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  padding: 4px 8px;
  font-size: 12px;
  color: var(--muted);
}
.scheme-chip strong { color: var(--ink); }
.scheme-flags { color: var(--color-primary); }
.link-btn {
  border: 0;
  background: none;
  color: var(--color-primary);
  cursor: pointer;
  padding: 0;
  font-size: 12px;
}

/* 人话优先：设计概览 + 模拟设置表单 */
.design-summary {
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-2);
  padding: 12px 16px;
  margin-bottom: 12px;
}
.summary-title { color: var(--ink); font-weight: 600; font-size: 14px; margin-bottom: 8px; }
.summary-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 8px 18px; }
.summary-item { display: flex; gap: 10px; font-size: 13px; }
.summary-k { flex: 0 0 68px; color: var(--muted); }
.summary-v { color: var(--ink); line-height: 1.5; }

.sim-form {
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-2);
  padding: 12px 16px;
  margin-bottom: 10px;
}
.sim-form-title { color: var(--ink); font-weight: 600; font-size: 14px; margin-bottom: 10px; }
.sim-form-row { display: flex; gap: 16px; flex-wrap: wrap; }
.sim-field { display: flex; flex-direction: column; gap: 4px; font-size: 12px; color: var(--muted); }
.sim-field select,
.sim-field input {
  background: var(--surface-3);
  color: var(--ink);
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 6px 10px;
  font-size: 13px;
  min-width: 130px;
}
.sim-form-hint { color: var(--muted); font-size: 12px; margin: 8px 0 0; }
.raw-toggle { margin: 8px 0; }
.report-fold { margin: 10px 0; font-size: 13px; }
.report-fold summary { cursor: pointer; color: var(--color-primary); }
.report-md {
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 12px;
  max-height: 320px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 12px;
  color: var(--ink);
  margin-top: 8px;
}
</style>