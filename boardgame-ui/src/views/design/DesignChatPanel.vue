<script setup lang="ts">
/**
 * 对话式设计面板（P3）：把 design-boardgame 7 阶段流程做成网页对话入口。
 *
 * - 左侧阶段进度（7 阶段，②③⑤⑦ 确认门高亮）
 * - 中间对话流（assistant/user/system 消息 + 结构化卡片）
 * - 右侧产物预览（game.yaml / rules.md / sims / 规则书）
 * 真实工具调用（remix/validate/run/sweep）由本面板编排，状态推进交给 flowEngine；
 * 话术/评审/产物由 flowReasoner 生成（可替换为 LLM）。
 */
import { computed, nextTick, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

import {
  remixGame, runSim, runSweep,
  type MechanismDetail, type RemixResponse, type SampleEntry,
} from '@/api/design'
import { saveDraft } from '@/api/designer'
import {
  addDecision, addSim, applyCompare, applyDraft, applyExport, applyReview,
  confirmStage, createFlow, finishFlow, GATE_STAGES, noteSystem, noteUser,
  rejectStage, selectIdea, setIdeas, stageDef, STAGES, submitIntent,
  type FlowMessage, type FlowState, type SimEvidence, type StageKey,
} from './flowEngine'
import {
  buildBorrowEntries as makeBorrow, buildExportArtifacts, buildReviewRows,
  buildRulesMarkdown, reasoner,
} from './flowReasoner'
import { serializeDraftContent, type WorkbenchDraftState } from './draftContent'

const props = defineProps<{
  samples: SampleEntry[]
  mechanisms: MechanismDetail[]
  /** 从草稿载入的会话快照；传入即续聊 */
  loadedFlow?: FlowState | null
}>()
const emit = defineEmits<{
  'draft-saved': []
  'send-to-workbench': [state: WorkbenchDraftState]
}>()

const flow = ref<FlowState>(props.loadedFlow ? { ...props.loadedFlow } : createFlow())
const input = ref('')
const busy = ref(false)
const draftName = ref('')
const savedDraftId = ref<number | null>(null)
const activeArtifact = ref<'game' | 'rules' | 'sims' | 'rulebook' | 'impl'>('game')
const chatEnd = ref<HTMLElement | null>(null)

/** 载入草稿时重置整段会话 */
watch(() => props.loadedFlow, (f) => {
  if (f) {
    flow.value = { ...f }
    savedDraftId.value = null
    activeArtifact.value = 'game'
  }
})

const currentStage = computed(() => stageDef(flow.value.stage))
const stageProgress = computed(() => STAGES.map(s => ({
  ...s,
  state: s.key === flow.value.stage
    ? 'current'
    : STAGES.indexOf(s) < STAGES.indexOf(currentStage.value) ? 'done' : 'todo',
})))
const allFlags = computed(() => flow.value.sims.flatMap(s => s.flags))
const canSend = computed(() => !busy.value && input.value.trim().length > 0)

function scrollBottom(): void {
  void nextTick(() => { if (chatEnd.value) chatEnd.value.scrollTop = chatEnd.value.scrollHeight })
}

function now(): string { return new Date().toISOString() }

function roleClass(m: FlowMessage): string {
  return m.role === 'user' ? 'mine' : m.role === 'system' ? 'sys' : 'bot'
}

function kindLabel(kind: FlowMessage['kind']): string {
  const map: Record<FlowMessage['kind'], string> = {
    text: '', intent: '意图', ideas: '创意候选', draft: '草案', compare: '样本对照',
    sim: '模拟报告', review: '评审', export: '导出',
  }
  return map[kind]
}

/* ==================== 阶段动作 ==================== */

/** ① 提交意图 / 迭代阶段用户文本：按当前阶段分流 */
async function send(): Promise<void> {
  const text = input.value.trim()
  if (!text || busy.value) return

  // 确认门未处理：把自由文本当作改判
  if (flow.value.pendingConfirm) {
    flow.value = rejectStage(flow.value, text, now())
    input.value = ''
    ElMessage.info('已记为改判，请重新确认本阶段')
    scrollBottom()
    return
  }

  if (flow.value.stage === 'intent' && !flow.value.intent) {
    busy.value = true
    input.value = ''
    try {
      const parsed = reasoner.parseIntent(text, { mechanisms: props.mechanisms, samples: props.samples })
      const brief = parsed.entry === 'creative'
        ? '我按机制库给你几个方向，选一个或说「都不满意，换个方向」。'
        : '收到，我把你的点子整理成了结构化意图。确认后进②起草规则。'
      flow.value = submitIntent(flow.value, parsed, brief, now())
      if (parsed.entry === 'creative') {
        const ideas = reasoner.buildIdeas(parsed, { mechanisms: props.mechanisms, samples: props.samples })
        flow.value = setIdeas(flow.value, ideas, '点选一个创意，或继续补充你的想法。', now())
      }
    } catch (e) {
      flow.value = noteSystem(flow.value, `解析意图失败：${(e as Error).message}`, now())
    } finally {
      busy.value = false
    }
    scrollBottom()
    return
  }

  if (flow.value.stage === 'iterate') {
    flow.value = addDecision(flow.value, text, reasoner.iterateBrief(text), now())
    input.value = ''
    scrollBottom()
    return
  }

  // 其他阶段：自由文本作为补充记入对话
  flow.value = noteUser(flow.value, text, now())
  input.value = ''
  scrollBottom()
}

function chooseIdea(id: string): void {
  const idea = flow.value.ideas.find(i => i.id === id)
  if (!idea) return
  flow.value = selectIdea(flow.value, id, `已选「${idea.pitch}」。确认后进②起草 game.yaml + rules.md。`, now())
  scrollBottom()
}

/** ② 起草：真实 remix 调用 + rules 文本 */
async function draftRules(): Promise<void> {
  if (!flow.value.intent) return
  busy.value = true
  try {
    const keywords = flow.value.intent.keywords.length
      ? flow.value.intent.keywords
      : [flow.value.intent.theme]
    const draft: RemixResponse = await remixGame(keywords, flow.value.intent.gameKey)
    const rulesText = buildRulesMarkdown(flow.value.intent, draft)
    flow.value = applyDraft(flow.value, {
      draft,
      gameText: draft.text,
      rulesText,
      assistantText: reasoner.draftBrief(draft, flow.value.intent!),
    }, now())
    activeArtifact.value = 'game'
  } catch (e) {
    flow.value = noteSystem(flow.value, `草案生成失败：${(e as Error).message}`, now())
  } finally {
    busy.value = false
  }
  scrollBottom()
}

/** ③ 样本对照（产物构建，无需网络） */
function compareSamples(): void {
  const mechs = flow.value.draft?.matched.map(m => m.key) ?? []
  const borrowed = makeBorrow(mechs, props.samples, flow.value.intent?.theme ?? '')
  flow.value = applyCompare(flow.value, { borrowed, assistantText: reasoner.compareBrief(borrowed) }, now())
  scrollBottom()
}

/** ④ 数值验证：真实 run/sweep 调用，支持配置文本编辑 */
const simConfigDraft = ref('')
watch(() => flow.value.configText, (v) => { simConfigDraft.value = v }, { immediate: true })

async function runOne(kind: 'run' | 'sweep'): Promise<void> {
  const gameText = flow.value.gameText
  const configText = simConfigDraft.value.trim() || flow.value.configText
  if (!gameText || !configText) {
    flow.value = noteSystem(flow.value, '缺少 game.yaml 或 sim 配置，无法跑模拟', now())
    return
  }
  busy.value = true
  try {
    const at = now()
    const id = `sim-${flow.value.sims.length + 1}-${Date.now().toString(36)}`
    let evidence: SimEvidence
    if (kind === 'sweep') {
      const res = await runSweep({ gameText, configText })
      evidence = {
        id, label: '参数扫描', configText, result: { rows: res.rows }, md: res.md, json: res.json,
        sweep: true, flags: res.flags ?? [], at,
      }
    } else {
      const res = await runSim({ gameText, configText })
      evidence = {
        id, label: '配置模拟', configText, result: res.result, md: res.md, json: res.json,
        seed: res.seed, runs: res.runs, flags: res.flags ?? [], at,
      }
    }
    flow.value = addSim(flow.value, evidence, at)
    flow.value = withAssistant(reasoner.validateBrief(flow.value.sims.flatMap(s => s.flags), flow.value.sims.length))
    activeArtifact.value = 'sims'
  } catch (e) {
    flow.value = noteSystem(flow.value, `模拟失败：${(e as Error).message}`, now())
  } finally {
    busy.value = false
  }
  scrollBottom()
}

/** ⑤ 评审（本地按 rubric + 红旗生成，不编造） */
function doReview(): void {
  const flags = flow.value.sims.flatMap(s => s.flags)
  const review = buildReviewRows(flags, flow.value.draft?.matched.map(m => m.key) ?? [])
  flow.value = applyReview(flow.value, { review, assistantText: reasoner.reviewBrief(review) }, now())
  scrollBottom()
}

/** ⑦ 导出（规则书 + 平台说明） */
function doExport(): void {
  const artifacts = buildExportArtifacts({
    intent: flow.value.intent, gameText: flow.value.gameText, rulesText: flow.value.rulesText,
    draft: flow.value.draft, sims: flow.value.sims, decisions: flow.value.decisions,
  })
  flow.value = applyExport(flow.value, { exports: artifacts, assistantText: reasoner.exportBrief() }, now())
  activeArtifact.value = 'rulebook'
  scrollBottom()
}

/** 追加一条 assistant 文本（用于模拟后再说一句，不改状态语义） */
function withAssistant(text: string): FlowState {
  return {
    ...flow.value,
    messages: [...flow.value.messages, {
      id: `m-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`,
      role: 'assistant', kind: 'text', text, at: now(),
    }],
  }
}

/* ==================== 确认门 / 推进 ==================== */

function primaryConfirmText(): string {
  switch (flow.value.stage) {
    case 'intent': return '确认意图，进入②起草规则'
    case 'draft': return '确认草案，进入③样本对照'
    case 'validate': return '证据够了，进入⑤评审'
    case 'iterate': return '裁决已定，进入⑦导出'
    default: return '确认'
  }
}

function confirm(): void {
  if (!flow.value.pendingConfirm) return
  if (flow.value.stage === 'export') {
    flow.value = finishFlow(flow.value, '导出已确认。可存成草稿或送入模拟工作台继续打磨。', now())
    ElMessage.success('设计导出完成')
  } else {
    const prompt = reasoner.gatePrompt(flow.value.stage, {
      intent: flow.value.intent, draft: flow.value.draft,
      simCount: flow.value.sims.length, flags: allFlags.value, review: flow.value.review,
    })
    flow.value = confirmStage(flow.value, prompt, now())
  }
  scrollBottom()
}

function reject(): void {
  flow.value = rejectStage(flow.value, '这里我想改一下', now())
  ElMessage.info('已记入改判，本阶段会重做')
  scrollBottom()
}

/** 无改动跳过迭代（仍需确认门） */
function skipIterate(): void {
  flow.value = addDecision(flow.value, '无改动，保留当前设计进入导出', reasoner.iterateBrief('无改动'), now())
  scrollBottom()
}

/** 阶段推进触发器：非确认态时执行该阶段的确定性动作 */
watch(
  () => [flow.value.stage, flow.value.pendingConfirm] as [StageKey, boolean],
  ([stage, pending]) => {
    if (pending || busy.value) return
    if (stage === 'draft' && flow.value.intent && !flow.value.draft) void draftRules()
    if (stage === 'compare') compareSamples()
    if (stage === 'review') doReview()
    if (stage === 'export' && !flow.value.exports) doExport()
  },
)

/* ==================== 存草稿 / 接力工作台 ==================== */

async function saveToDraft(): Promise<void> {
  const name = draftName.value.trim() || flow.value.intent?.theme || '对话设计草稿'
  busy.value = true
  try {
    const id = await saveDraft({
      id: savedDraftId.value,
      name,
      gameText: flow.value.gameText,
      configText: serializeDraftContent({
        board: [],
        conversation: { state: flow.value },
        workbench: {
          simConfig: simConfigDraft.value || flow.value.configText,
          sourceLabel: `对话设计：${name}`,
          run: flow.value.sims.find(s => !s.sweep)
            ? { result: flow.value.sims.find(s => !s.sweep)!.result, md: flow.value.sims.find(s => !s.sweep)!.md,
                json: flow.value.sims.find(s => !s.sweep)!.json ?? '{}', seed: flow.value.sims.find(s => !s.sweep)!.seed ?? 42,
                runs: flow.value.sims.find(s => !s.sweep)!.runs ?? 0, savedAt: now() }
            : null,
          sweep: flow.value.sims.find(s => s.sweep)
            ? { rows: (flow.value.sims.find(s => s.sweep)!.result.rows ?? []) as any,
                md: flow.value.sims.find(s => s.sweep)!.md, json: flow.value.sims.find(s => s.sweep)!.json ?? '{}', savedAt: now() }
            : null,
        },
      }),
    })
    savedDraftId.value = id
    draftName.value = name
    ElMessage.success('对话设计已存草稿，可随时续聊')
    emit('draft-saved')
  } catch (e) {
    ElMessage.error(`存草稿失败：${(e as Error).message}`)
  } finally {
    busy.value = false
  }
}

function toWorkbench(): void {
  const state: WorkbenchDraftState = {
    id: null,
    name: draftName.value.trim() || flow.value.intent?.theme || '对话设计',
    sourceLabel: '对话设计接力',
    gameText: flow.value.gameText,
    simConfig: simConfigDraft.value || flow.value.configText,
    board: [],
    run: null,
    sweep: null,
    comparison: [],
  }
  emit('send-to-workbench', state)
  ElMessage.success('已送入模拟工作台')
}

function download(content: string, filename: string, type: string): void {
  const blob = new Blob([content], { type })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}

function resetFlow(): void {
  flow.value = createFlow()
  savedDraftId.value = null
  draftName.value = ''
  activeArtifact.value = 'game'
  input.value = ''
  ElMessage.info('已开始新设计')
}
</script>

<template>
  <div class="chat-design">
    <!-- 阶段进度条 -->
    <div class="stage-rail">
      <div
        v-for="s in stageProgress" :key="s.key"
        class="stage-node" :class="[s.state, { gate: GATE_STAGES.includes(s.key) }]"
        :title="`${s.no}${s.title} · ${s.hint}`"
      >
        <span class="stage-no">{{ s.no }}</span>
        <span class="stage-title">{{ s.title }}</span>
        <span v-if="GATE_STAGES.includes(s.key)" class="gate-mark">确认</span>
      </div>
    </div>

    <div class="chat-grid">
      <!-- 对话流 -->
      <section class="chat-stream">
        <div class="chat-head">
          <div>
            <strong>设计对话</strong>
            <span class="stage-now">当前：{{ currentStage.no }}{{ currentStage.title }}</span>
          </div>
          <button class="btn btn-ghost btn-sm" type="button" @click="resetFlow">+ 新设计</button>
        </div>

        <div ref="chatEnd" class="messages">
          <div v-for="m in flow.messages" :key="m.id" class="msg" :class="roleClass(m)">
            <div class="msg-role">{{ m.role === 'user' ? '我' : m.role === 'system' ? '系统' : '设计师助手' }}</div>
            <div class="msg-bubble">
              <span v-if="kindLabel(m.kind)" class="msg-kind">{{ kindLabel(m.kind) }}</span>
              <pre class="msg-text">{{ m.text }}</pre>
            </div>
          </div>
          <div v-if="busy" class="msg bot">
            <div class="msg-role">设计师助手</div>
            <div class="msg-bubble"><span class="typing">正在处理…</span></div>
          </div>
        </div>

        <!-- ① 创意候选：点选 -->
        <div v-if="flow.stage === 'intent' && flow.ideas.length && !flow.selectedIdeaId && !flow.pendingConfirm" class="idea-list">
          <button v-for="idea in flow.ideas" :key="idea.id" class="idea-card" type="button" @click="chooseIdea(idea.id)">
            <strong>{{ idea.pitch }}</strong>
            <span>机制：{{ idea.mechanisms.join('、') }} · 复杂度 {{ idea.complexity }}/5</span>
            <span v-if="idea.sampleKey">参考样本：{{ idea.sampleKey }}</span>
          </button>
        </div>

        <!-- ④ 模拟配置编辑 + 再跑一组 -->
        <div v-if="flow.stage === 'validate'" class="sim-controls">
          <label class="field-label">模拟配置（可改 seed / runs / policy）</label>
          <textarea v-model="simConfigDraft" class="config-input" rows="6" spellcheck="false" />
          <div class="sim-actions">
            <button class="btn btn-ghost btn-sm" type="button" :disabled="busy" @click="runOne('run')">跑配置模拟</button>
            <button class="btn btn-ghost btn-sm" type="button" :disabled="busy" @click="runOne('sweep')">跑参数扫描</button>
            <span v-if="flow.sims.length" class="sim-count">已跑 {{ flow.sims.length }} 组 · 红旗 {{ allFlags.length }} 条</span>
          </div>
        </div>

        <!-- 确认门 -->
        <div v-if="flow.pendingConfirm" class="confirm-bar">
          <span class="confirm-hint">
            <span class="gate-chip">需确认</span>
            {{ primaryConfirmText() }}
          </span>
          <div class="confirm-actions">
            <button class="btn btn-ghost btn-sm" type="button" :disabled="busy" @click="reject">改一下</button>
            <button class="btn btn-primary btn-sm" type="button" :disabled="busy" @click="confirm">
              {{ flow.stage === 'export' ? '确认导出' : '确认继续' }}
            </button>
          </div>
        </div>

        <!-- ⑥ 无改动跳过 -->
        <div v-if="flow.stage === 'iterate' && !flow.pendingConfirm" class="skip-row">
          <button class="btn btn-ghost btn-sm" type="button" @click="skipIterate">无改动，直接导出</button>
        </div>

        <!-- 输入 -->
        <div class="composer">
          <textarea
            v-model="input" class="composer-input" rows="3"
            :placeholder="flow.stage === 'intent' ? '描述你的点子：主题、人数、时长、希望玩家在哪个时刻觉得有趣…' : flow.stage === 'iterate' ? '说出你的裁决/改动，例如「加个落后补偿」…' : '补充想法（会记入对话）…'"
            @keydown.enter.exact.prevent="send"
          />
          <div class="composer-actions">
            <span class="composer-tip">{{ flow.pendingConfirm ? '确认门待处理：输入内容视为改判' : 'Enter 发送' }}</span>
            <button class="btn btn-primary btn-sm" type="button" :disabled="!canSend" @click="send">发送</button>
          </div>
        </div>
      </section>

      <!-- 产物预览 -->
      <aside class="artifact-pane">
        <div class="artifact-head">
          <strong>产物</strong>
          <span v-if="savedDraftId" class="saved-tag">已存草稿 #{{ savedDraftId }}</span>
        </div>
        <div class="artifact-tabs">
          <button v-for="t in ([['game','game.yaml'],['rules','rules.md'],['sims','模拟'],['rulebook','规则书'],['impl','植入说明']] as const)"
            :key="t[0]" type="button" class="tab" :class="{ active: activeArtifact === t[0] }"
            @click="activeArtifact = t[0]">{{ t[1] }}</button>
        </div>
        <pre v-if="activeArtifact === 'game'" class="artifact-body">{{ flow.gameText || '（②起草后生成）' }}</pre>
        <pre v-else-if="activeArtifact === 'rules'" class="artifact-body">{{ flow.rulesText || '（②起草后生成）' }}</pre>
        <div v-else-if="activeArtifact === 'sims'" class="artifact-body">
          <div v-if="!flow.sims.length" class="artifact-empty">（④跑模拟后生成报告）</div>
          <div v-for="s in flow.sims" :key="s.id" class="sim-item">
            <div class="sim-item-head">
              <strong>{{ s.label }}</strong>
              <span>红旗 {{ s.flags.length }}</span>
              <button class="btn btn-ghost btn-xs" type="button" @click="download(s.md, `${s.id}.md`, 'text/markdown;charset=utf-8')">下载</button>
            </div>
            <pre class="sim-md">{{ s.md }}</pre>
          </div>
        </div>
        <pre v-else-if="activeArtifact === 'rulebook'" class="artifact-body">{{ flow.exports?.rulebook || '（⑦导出后生成）' }}</pre>
        <pre v-else class="artifact-body">{{ flow.exports?.implNotes || '（⑦导出后生成）' }}</pre>

        <div class="artifact-footer">
          <div class="save-row">
            <input v-model="draftName" class="name-input" placeholder="草稿名（默认用主题）" maxlength="100" />
            <button class="btn btn-primary btn-sm" type="button" :disabled="busy" @click="saveToDraft">存草稿</button>
          </div>
          <button class="btn btn-ghost btn-sm wide" type="button" @click="toWorkbench">送入模拟工作台 →</button>
          <button v-if="flow.exports" class="btn btn-ghost btn-sm wide" type="button"
            @click="download(flow.exports!.rulebook, 'rulebook.md', 'text/markdown;charset=utf-8')">下载规则书 md</button>
        </div>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.chat-design { display: flex; flex-direction: column; gap: 14px; }
.stage-rail { display: flex; gap: 6px; flex-wrap: wrap; }
.stage-node {
  display: inline-flex; align-items: center; gap: 6px;
  padding: 6px 10px; border: 1px solid var(--line); border-radius: 999px;
  background: var(--surface-2); color: var(--muted); font-size: 12px;
}
.stage-node.current { border-color: var(--color-primary); color: var(--color-primary); background: var(--accent-soft); }
.stage-node.done { border-color: var(--ok); color: var(--ok); }
.stage-no { font-weight: 700; }
.gate-mark { font-size: 10px; padding: 1px 5px; border-radius: 8px; background: var(--advance); color: var(--advance-ink); }
.chat-grid { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 0.9fr); gap: 14px; align-items: start; }
@media (max-width: 900px) { .chat-grid { grid-template-columns: 1fr; } }

.chat-stream { display: flex; flex-direction: column; border: 1px solid var(--line); border-radius: var(--radius); background: var(--surface-2); overflow: hidden; }
.chat-head { display: flex; justify-content: space-between; align-items: center; padding: 10px 14px; border-bottom: 1px solid var(--line); }
.chat-head strong { color: var(--ink); }
.stage-now { margin-left: 10px; color: var(--muted); font-size: 12px; }
.messages { max-height: 460px; overflow-y: auto; padding: 14px; display: flex; flex-direction: column; gap: 12px; }
.msg { display: flex; flex-direction: column; gap: 4px; max-width: 92%; }
.msg.mine { align-self: flex-end; align-items: flex-end; }
.msg.sys { align-self: center; }
.msg-role { font-size: 11px; color: var(--muted); }
.msg-bubble { padding: 9px 12px; border-radius: 12px; background: var(--surface-3); border: 1px solid var(--line); }
.msg.mine .msg-bubble { background: var(--accent-soft); border-color: var(--accent-line); }
.msg.sys .msg-bubble { border-style: dashed; }
.msg-kind { display: inline-block; font-size: 10px; padding: 1px 6px; margin-bottom: 4px; border-radius: 6px; background: var(--advance); color: var(--advance-ink); }
.msg-text { margin: 0; white-space: pre-wrap; word-break: break-word; color: var(--ink); font-family: var(--font-body); font-size: 13px; line-height: 1.55; }
.typing { color: var(--muted); font-size: 12px; }

.idea-list { display: flex; flex-direction: column; gap: 8px; padding: 0 14px 12px; }
.idea-card { display: flex; flex-direction: column; gap: 4px; text-align: left; padding: 10px 12px; border: 1px solid var(--line); border-radius: 10px; background: var(--surface-3); cursor: pointer; color: var(--ink); }
.idea-card:hover { border-color: var(--color-primary); }
.idea-card span { color: var(--muted); font-size: 12px; }

.sim-controls { padding: 10px 14px; border-top: 1px solid var(--line); display: flex; flex-direction: column; gap: 8px; }
.field-label { color: var(--muted); font-size: 12px; }
.config-input, .composer-input { width: 100%; box-sizing: border-box; background: var(--surface-3); color: var(--ink); border: 1px solid var(--line); border-radius: 8px; padding: 8px 10px; font-family: var(--font-body); font-size: 12px; resize: vertical; }
.sim-actions, .composer-actions { display: flex; align-items: center; gap: 8px; }
.sim-count { color: var(--muted); font-size: 12px; }

.confirm-bar { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; margin: 0 14px 10px; padding: 10px 12px; border: 1px solid var(--advance); border-radius: 10px; background: var(--surface-3); }
.confirm-hint { color: var(--ink); font-size: 13px; display: flex; align-items: center; gap: 8px; }
.gate-chip { color: var(--advance-ink); background: var(--advance); border-radius: 8px; padding: 2px 7px; font-size: 11px; }
.confirm-actions { display: flex; gap: 8px; }
.skip-row { padding: 0 14px 8px; }

.composer { border-top: 1px solid var(--line); padding: 10px 14px; display: flex; flex-direction: column; gap: 8px; }
.composer-tip { color: var(--muted); font-size: 11px; margin-right: auto; }

.artifact-pane { display: flex; flex-direction: column; border: 1px solid var(--line); border-radius: var(--radius); background: var(--surface-2); padding: 12px; gap: 10px; }
.artifact-head { display: flex; justify-content: space-between; align-items: center; color: var(--ink); }
.saved-tag { color: var(--ok); font-size: 11px; }
.artifact-tabs { display: flex; flex-wrap: wrap; gap: 4px; }
.tab { border: 1px solid var(--line); background: transparent; color: var(--muted); border-radius: 8px; padding: 4px 9px; font-size: 12px; cursor: pointer; }
.tab.active { color: var(--color-primary); border-color: var(--color-primary); background: var(--accent-soft); }
.artifact-body { margin: 0; max-height: 420px; overflow-y: auto; white-space: pre-wrap; word-break: break-word; background: var(--surface-3); border: 1px solid var(--line); border-radius: 8px; padding: 10px; color: var(--ink); font-size: 12px; line-height: 1.5; }
.artifact-empty { color: var(--muted); font-size: 12px; padding: 12px; text-align: center; }
.sim-item { border-bottom: 1px solid var(--line); padding: 8px 0; }
.sim-item-head { display: flex; align-items: center; gap: 8px; color: var(--ink); }
.sim-item-head span { color: var(--muted); font-size: 11px; }
.sim-md { margin: 6px 0 0; max-height: 180px; overflow: auto; white-space: pre-wrap; font-size: 11px; color: var(--ink); }
.artifact-footer { display: flex; flex-direction: column; gap: 8px; border-top: 1px solid var(--line); padding-top: 10px; }
.save-row { display: flex; gap: 8px; }
.name-input { flex: 1; min-width: 0; background: var(--surface-3); color: var(--ink); border: 1px solid var(--line); border-radius: 8px; padding: 6px 9px; font-size: 12px; }
.wide { width: 100%; }
</style>
