/**
 * 对话式设计流程引擎（P3）。
 *
 * 把 `.claude/skills/design-boardgame/SKILL.md` 的 7 阶段主流程编码成纯状态机：
 *   ①明确意图 → ②起草结构化规则 → ③样本对照 → ④数值验证 → ⑤评审 → ⑥迭代 → ⑦导出
 * 其中 ②③⑤⑦ 为确认门（GATE），未经用户确认不推进；用户改判以用户为准。
 *
 * 设计边界：
 * - 纯函数、零 I/O。所有真实工具调用（remix / validate / run / sweep）由面板层编排后
 *   以 action 回灌；引擎只负责阶段推进、确认门、消息流与产物聚合。
 * - 所有阶段决策与理由进 journal（对应 skill 的 journal.md 纪律）。
 * - 阶段元数据只在这里定义一次；面板与测试共用。
 *
 * 无 LLM 时不阻塞：话术由 flowReasoner 的模板实现生成；将来接 LLM 只需替换 reasoner，
 * 状态机与确认门语义不变。
 */
import type { BalanceFlag, MechanismDetail, RemixResponse, SampleEntry } from '@/api/design'

export type StageKey = 'intent' | 'draft' | 'compare' | 'validate' | 'review' | 'iterate' | 'export'

/** 阶段定义：confirm=true 表示进入该阶段前必须经过用户确认（skill 的 ②③⑤⑦） */
export interface StageDef {
  key: StageKey
  no: string
  title: string
  hint: string
  confirm: boolean
}

export const STAGES: StageDef[] = [
  { key: 'intent', no: '①', title: '明确意图', hint: '主题、人数、时长、核心体验、主导机制候选', confirm: false },
  { key: 'draft', no: '②', title: '起草规则', hint: 'game.yaml + rules.md，机制标签先入词汇表', confirm: true },
  { key: 'compare', no: '③', title: '样本对照', hint: '借鉴了哪些样本的哪些特征、改了什么、为什么', confirm: true },
  { key: 'validate', no: '④', title: '数值验证', hint: '配置驱动跑模拟，平衡论断引用报告', confirm: false },
  { key: 'review', no: '⑤', title: '评审', hint: '逐条过设计红旗，通过/风险/不适用 + 理由', confirm: true },
  { key: 'iterate', no: '⑥', title: '迭代', hint: '按用户裁决修改，重跑受影响的模拟', confirm: false },
  { key: 'export', no: '⑦', title: '导出', hint: '实体规则书 / 平台植入说明，确认后落库', confirm: true },
]

export const GATE_STAGES: StageKey[] = STAGES.filter(s => s.confirm).map(s => s.key)

export function stageIndex(key: StageKey): number {
  return STAGES.findIndex(s => s.key === key)
}

export function stageDef(key: StageKey): StageDef {
  return STAGES.find(s => s.key === key) ?? STAGES[0]!
}

/** 对话消息：assistant / user / system 三种角色，kind 决定面板如何渲染附件 */
export type MessageRole = 'assistant' | 'user' | 'system'
export type MessageKind = 'text' | 'intent' | 'ideas' | 'draft' | 'compare' | 'sim' | 'review' | 'export'

export interface FlowMessage {
  id: string
  role: MessageRole
  kind: MessageKind
  text: string
  at: string
}

/** ①的产出：结构化意图（双入口：带点子 / 求创意） */
export interface DesignIntent {
  entry: 'idea' | 'creative'
  theme: string
  playersMin: number
  playersMax: number
  durationMin: number
  complexity: number
  coreExperience: string
  keywords: string[]
  gameKey: string
}

/** 求创意入口产出的候选案（②前供用户挑选） */
export interface IdeaOption {
  id: string
  pitch: string
  mechanisms: string[]
  sampleKey: string
  complexity: number
}

/** ③的产出：一条借鉴记录（skill 要求注明来源 + 改动 + 理由） */
export interface BorrowEntry {
  sampleKey: string
  sampleName: string
  feature: string
  change: string
  reason: string
}

/** ④的产出：一次模拟证据（配置 + 报告 + 红旗） */
export interface SimEvidence {
  id: string
  label: string
  configText: string
  result: Record<string, unknown>
  md: string
  json?: string
  seed?: number
  runs?: number
  /** 是否参数扫描（用于接力工作台时还原 run/sweep 字段） */
  sweep?: boolean
  flags: BalanceFlag[]
  at: string
}

/** ⑤的产出：逐条评审（9 条 rubric） */
export interface ReviewRow {
  key: string
  rubric: string
  verdict: '通过' | '风险' | '不适用'
  reason: string
}

/** ⑦的产出 */
export interface ExportArtifacts {
  rulebook: string
  implNotes: string
}

/** 完整会话状态（可序列化进草稿信封 conversation 段） */
export interface FlowState {
  version: number
  sessionId: string
  stage: StageKey
  /** 当前阶段是否未确认（确认门：为 true 时禁止推进） */
  pendingConfirm: boolean
  messages: FlowMessage[]
  intent: DesignIntent | null
  ideas: IdeaOption[]
  selectedIdeaId: string | null
  gameText: string
  rulesText: string
  configText: string
  draft: RemixResponse | null
  borrowed: BorrowEntry[]
  sims: SimEvidence[]
  review: ReviewRow[]
  journal: string[]
  exports: ExportArtifacts | null
  /** 用户裁决/改判的累积文本，⑥迭代用 */
  decisions: string[]
  startedAt: string
  updatedAt: string
}

export const FLOW_VERSION = 1

let seq = 0
function mid(): string {
  seq += 1
  return `m${Date.now().toString(36)}-${seq}`
}

function msg(role: MessageRole, kind: MessageKind, text: string, at: string): FlowMessage {
  return { id: mid(), role, kind, text, at }
}

/** 新建会话：assistant 开场白点明 7 阶段与确认门，不假装是通用聊天机器人 */
export function createFlow(now = new Date().toISOString(), sessionId = `flow-${Date.now().toString(36)}`): FlowState {
  const text = '我会按 7 个阶段陪你把点子做成可验证的设计：明确意图 → 起草规则 → 样本对照 → 数值验证 → 评审 → 迭代 → 导出。\n'
    + '其中「起草规则 / 样本对照 / 评审 / 导出」四步会先给你看产物，你确认后才推进；你的改判永远优先。\n'
    + '现在告诉我：你想做一个什么游戏？（主题、人数、时长、你希望玩家在哪个时刻觉得有趣；也可以只给个模糊方向，我从机制库出创意。）'
  return {
    version: FLOW_VERSION,
    sessionId,
    stage: 'intent',
    pendingConfirm: false,
    messages: [msg('assistant', 'text', text, now)],
    intent: null,
    ideas: [],
    selectedIdeaId: null,
    gameText: '',
    rulesText: '',
    configText: '',
    draft: null,
    borrowed: [],
    sims: [],
    review: [],
    journal: [],
    exports: null,
    decisions: [],
    startedAt: now,
    updatedAt: now,
  }
}

function withMessage(state: FlowState, message: FlowMessage, patch: Partial<FlowState> = {}): FlowState {
  return {
    ...state,
    ...patch,
    messages: [...state.messages, message],
    updatedAt: message.at,
  }
}

function journalLine(state: FlowState, line: string, at: string): string[] {
  return [...state.journal, `${at.slice(0, 16).replace('T', ' ')} ${line}`]
}

/**
 * ① 用户提交意图。creative 入口先出 2~3 个创意供挑选（ideas 由 reasoner 生成后回灌
 * → 见 setIdeas），不直接替用户定主题。
 */
export function submitIntent(
  state: FlowState,
  intent: DesignIntent,
  assistantText: string,
  now = new Date().toISOString(),
): FlowState {
  const summary = [
    `主题：${intent.theme || '（未定）'}`,
    `人数：${intent.playersMin}-${intent.playersMax} 人`,
    `时长：约 ${intent.durationMin} 分钟`,
    `复杂度：${intent.complexity}/5`,
    `核心体验：${intent.coreExperience || '（未定）'}`,
    `线索：${intent.keywords.join('、') || '（无）'}`,
  ].join('\n')
  let s = withMessage(state, msg('user', 'intent', summary, now), { intent })
  s = withMessage(s, msg('assistant', 'text', assistantText, now))
  s = {
    ...s,
    journal: journalLine(s, `①明确意图：${intent.entry === 'creative' ? '求创意' : '带点子'}｜${summary.replace(/\n/g, '；')}`, now),
  }
  // creative 入口：停在本阶段等 selectIdea；idea 入口：等确认门进 ②
  return { ...s, pendingConfirm: intent.entry === 'idea' }
}

/** 求创意入口：回灌候选案（reasoner 产出），仍停在 ① 等用户挑选 */
export function setIdeas(state: FlowState, ideas: IdeaOption[], assistantText: string, now = new Date().toISOString()): FlowState {
  let s = withMessage(state, msg('assistant', 'ideas', assistantText, now), { ideas })
  s = { ...s, journal: journalLine(s, `①创意候选：${ideas.map(i => i.pitch).join(' / ')}`, now) }
  return s
}

/** 用户挑定创意 → 写回意图并进入确认门（准备进 ②） */
export function selectIdea(state: FlowState, id: string, assistantText: string, now = new Date().toISOString()): FlowState {
  const idea = state.ideas.find(i => i.id === id)
  if (!idea) return state
  const intent: DesignIntent = state.intent
    ? { ...state.intent, theme: idea.pitch, keywords: idea.mechanisms, complexity: idea.complexity }
    : {
      entry: 'creative',
      theme: idea.pitch,
      playersMin: 2,
      playersMax: 4,
      durationMin: 30,
      complexity: idea.complexity,
      coreExperience: idea.pitch,
      keywords: idea.mechanisms,
      gameKey: idea.sampleKey || 'newGame',
    }
  let s = withMessage(state, msg('user', 'text', `我选「${idea.pitch}」`, now), { intent, selectedIdeaId: id })
  s = withMessage(s, msg('assistant', 'text', assistantText, now))
  s = { ...s, journal: journalLine(s, `①用户选定创意「${idea.pitch}」，主导机制 ${idea.mechanisms.join('、')}`, now) }
  return { ...s, pendingConfirm: true }
}

/**
 * 通用推进：确认当前确认门，进入下一阶段。
 * 只有 pendingConfirm=true 才能推进——这是 skill「未经确认不推进阶段」的硬约束。
 */
export function confirmStage(state: FlowState, assistantText: string, now = new Date().toISOString()): FlowState {
  if (!state.pendingConfirm) return state
  const next = stageIndex(state.stage) + 1
  const key: StageKey = STAGES[next]?.key ?? 'export'
  let s = withMessage(state, msg('user', 'text', '确认，继续', now), { stage: key, pendingConfirm: false })
  s = withMessage(s, msg('assistant', 'text', assistantText, now))
  return { ...s, journal: journalLine(s, `用户确认进入 ${stageDef(key).no}${stageDef(key).title}`, now) }
}

/** 用户在确认门改判：驳回产物，回到本阶段重做（stage 不变，解锁待确认态） */
export function rejectStage(state: FlowState, reason: string, now = new Date().toISOString()): FlowState {
  if (!state.pendingConfirm) return state
  let s = withMessage(state, msg('user', 'text', reason || '这里我想改一下', now), { pendingConfirm: false })
  s = withMessage(s, msg('assistant', 'text', '好，按你的意见重做这一阶段；改判已记入设计日志。', now))
  s = {
    ...s,
    decisions: [...s.decisions, reason],
    journal: journalLine(s, `用户在 ${stageDef(state.stage).no} 改判：${reason}`, now),
  }
  return s
}

/** ② 起草：remix 草案 + rules.md 回灌，停在确认门等进 ③ */
export function applyDraft(
  state: FlowState,
  payload: { draft: RemixResponse; gameText: string; rulesText: string; assistantText: string },
  now = new Date().toISOString(),
): FlowState {
  const { draft, gameText, rulesText, assistantText } = payload
  let s = withMessage(state, msg('assistant', 'draft', assistantText, now), {
    draft,
    gameText,
    rulesText,
    configText: draft.configText || state.configText,
  })
  const borrowedNote = draft.matched.map(m => `${m.name}(${m.via.join('/')})`).join('、')
  s = { ...s, journal: journalLine(s, `②起草规则：机制 ${borrowedNote || '模板回退'}；数值模板「${draft.templateLabel}」为起点非结论`, now) }
  return { ...s, pendingConfirm: true }
}

/**
 * ③ 样本对照回灌 → 自动进 ④（④不是确认门）。
 * 确认门语义：②/③/⑤/⑦ 是「进入前要确认」的阶段，确认发生在上一阶段产出之后：
 *   ①产出→确认→②；②产出→确认→③；③产出→自动进④；④产出→确认→⑤；
 *   ⑤产出→自动进⑥；⑥产出→确认→⑦；⑦产出→最终确认落库。
 */
export function applyCompare(
  state: FlowState,
  payload: { borrowed: BorrowEntry[]; assistantText: string },
  now = new Date().toISOString(),
): FlowState {
  let s = withMessage(state, msg('assistant', 'compare', payload.assistantText, now), {
    borrowed: payload.borrowed,
    stage: 'validate',
    pendingConfirm: false,
  })
  const lines = payload.borrowed.map(b => `${b.sampleKey}：${b.feature} → ${b.change}（${b.reason}）`)
  s = { ...s, journal: journalLine(s, `③样本对照：${lines.join('；') || '无可借鉴样本，按原创结构推进'}`, now) }
  return s
}

/** ④ 数值验证：可多次回灌（两层经济 / 扫描 / 计分手牌）；有证据后开确认门进 ⑤ */
export function addSim(state: FlowState, evidence: SimEvidence, now = new Date().toISOString()): FlowState {
  const s = withMessage(state, msg('assistant', 'sim', evidence.md || `${evidence.label} 模拟完成`, now), {
    sims: [...state.sims, evidence],
    pendingConfirm: true,
  })
  return { ...s, journal: journalLine(s, `④数值验证：${evidence.label}（红旗 ${evidence.flags.length} 条）`, now) }
}

/** ⑤ 评审回灌 → 自动进 ⑥（⑥不是确认门） */
export function applyReview(
  state: FlowState,
  payload: { review: ReviewRow[]; assistantText: string },
  now = new Date().toISOString(),
): FlowState {
  let s = withMessage(state, msg('assistant', 'review', payload.assistantText, now), {
    review: payload.review,
    stage: 'iterate',
    pendingConfirm: false,
  })
  const risks = payload.review.filter(r => r.verdict === '风险').map(r => r.rubric)
  s = {
    ...s,
    journal: journalLine(s, `⑤评审：通过 ${payload.review.filter(r => r.verdict === '通过').length} / 风险 ${risks.length} / 不适用 ${payload.review.filter(r => r.verdict === '不适用').length}${risks.length ? `；风险项 ${risks.join('、')}` : ''}`, now),
  }
  return s
}

/** ⑥ 迭代：累积用户裁决（可多次），有裁决后开确认门进 ⑦ */
export function addDecision(state: FlowState, decision: string, assistantText: string, now = new Date().toISOString()): FlowState {
  if (!decision.trim()) return state
  let s = withMessage(state, msg('user', 'text', decision, now), {
    decisions: [...state.decisions, decision],
    pendingConfirm: true,
  })
  s = withMessage(s, msg('assistant', 'text', assistantText, now))
  return { ...s, journal: journalLine(s, `⑥迭代裁决：${decision}`, now) }
}

/** ⑦ 导出回灌，停在最终确认门 */
export function applyExport(
  state: FlowState,
  payload: { exports: ExportArtifacts; assistantText: string },
  now = new Date().toISOString(),
): FlowState {
  let s = withMessage(state, msg('assistant', 'export', payload.assistantText, now), { exports: payload.exports })
  s = { ...s, journal: journalLine(s, '⑦导出：规则书 + 平台植入说明已生成', now) }
  return { ...s, pendingConfirm: true }
}

/** 最终确认：导出落库后会话完成，不再有下一阶段 */
export function finishFlow(state: FlowState, assistantText: string, now = new Date().toISOString()): FlowState {
  if (!state.pendingConfirm || state.stage !== 'export') return state
  let s = withMessage(state, msg('user', 'text', '确认导出', now), { pendingConfirm: false })
  s = withMessage(s, msg('assistant', 'text', assistantText, now))
  return { ...s, journal: journalLine(s, '用户确认导出，会话完成', now) }
}

/** 面板追加一条系统提示（工具失败等），不影响阶段与确认门 */
export function noteSystem(state: FlowState, text: string, now = new Date().toISOString()): FlowState {
  return withMessage(state, msg('system', 'text', text, now))
}

/** 面板追加一条用户自由文本（非结构化阶段的追问/补充），不改变阶段与确认门 */
export function noteUser(state: FlowState, text: string, now = new Date().toISOString()): FlowState {
  if (!text.trim()) return state
  return withMessage(state, msg('user', 'text', text, now))
}

/* ==================== 草稿持久化 ==================== */

export interface FlowSection {
  state: FlowState
}

function isStageKey(v: unknown): v is StageKey {
  return typeof v === 'string' && STAGES.some(s => s.key === v)
}

/** 归一化从草稿读回的会话；坏字段降级为空，绝不因历史数据崩页面 */
export function normalizeFlow(raw: unknown): FlowState | null {
  if (!raw || typeof raw !== 'object') return null
  const r = raw as Record<string, unknown>
  const state = (r.state && typeof r.state === 'object' ? r.state : r) as Record<string, unknown>
  if (!isStageKey(state.stage)) return null
  const messages = Array.isArray(state.messages)
    ? state.messages.filter((m): m is FlowMessage => !!m && typeof m === 'object' && typeof (m as Record<string, unknown>).text === 'string')
    : []
  return {
    version: FLOW_VERSION,
    sessionId: typeof state.sessionId === 'string' ? state.sessionId : `flow-restored-${Date.now().toString(36)}`,
    stage: state.stage,
    pendingConfirm: state.pendingConfirm === true,
    messages: messages.map(m => ({
      id: typeof m.id === 'string' ? m.id : mid(),
      role: m.role === 'user' || m.role === 'system' ? m.role : 'assistant',
      kind: (['text', 'intent', 'ideas', 'draft', 'compare', 'sim', 'review', 'export'] as MessageKind[]).includes(m.kind) ? m.kind : 'text',
      text: m.text,
      at: typeof m.at === 'string' ? m.at : '',
    })),
    intent: (state.intent && typeof state.intent === 'object' ? state.intent : null) as DesignIntent | null,
    ideas: Array.isArray(state.ideas) ? state.ideas as IdeaOption[] : [],
    selectedIdeaId: typeof state.selectedIdeaId === 'string' ? state.selectedIdeaId : null,
    gameText: typeof state.gameText === 'string' ? state.gameText : '',
    rulesText: typeof state.rulesText === 'string' ? state.rulesText : '',
    configText: typeof state.configText === 'string' ? state.configText : '',
    draft: (state.draft && typeof state.draft === 'object' ? state.draft : null) as RemixResponse | null,
    borrowed: Array.isArray(state.borrowed) ? state.borrowed as BorrowEntry[] : [],
    sims: Array.isArray(state.sims) ? state.sims as SimEvidence[] : [],
    review: Array.isArray(state.review) ? state.review as ReviewRow[] : [],
    journal: Array.isArray(state.journal) ? state.journal.filter((x): x is string => typeof x === 'string') : [],
    exports: (state.exports && typeof state.exports === 'object' ? state.exports : null) as ExportArtifacts | null,
    decisions: Array.isArray(state.decisions) ? state.decisions.filter((x): x is string => typeof x === 'string') : [],
    startedAt: typeof state.startedAt === 'string' ? state.startedAt : '',
    updatedAt: typeof state.updatedAt === 'string' ? state.updatedAt : '',
  }
}

/** 供面板使用的静态数据快照类型（mechanisms/samples 从 index 下发，不进会话状态） */
export interface FlowRefs {
  mechanisms: MechanismDetail[]
  samples: SampleEntry[]
}
