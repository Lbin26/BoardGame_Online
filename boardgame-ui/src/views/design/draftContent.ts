/**
 * 设计草稿的统一内容封装（P0 打通断点的核心数据层）。
 *
 * 背景：草稿表只有 game_text / config_text 两列。
 *   - game_text 存游戏文档 YAML；
 *   - config_text 现在存本文件定义的版本化 JSON 信封，可同时容纳「便签墙」与
 *     「模拟工作台整页（sim 配置 + 来源 + 最近一次运行/扫描报告）」。
 *
 * 兼容策略（旧草稿不能丢）：
 *   - 新信封 kind = 'dicego-draft-content'；
 *   - 旧便签草稿 kind = 'dicego-sticky-board' → 还原为 board，workbench 为空；
 *   - 更早的纯文本 config_text → 交给 parseBoard 兜底成一张便签。
 *
 * 这样「重组草案存草稿 / 模拟报告回流 / 工作台整页保存」三条链路共用同一个
 * 落库结构；同一份草稿既能继续编辑便签，也能在工作台里继续跑模拟。
 */
import type { BalanceFlag, RunResponse, SweepResponse } from '@/api/design'
import { parseBoard, type StickyNote } from './stickyBoard'
import type { ChartModel } from './simCharts'
import { normalizeFlow, type FlowState } from './flowEngine'

const DRAFT_KIND = 'dicego-draft-content'
const DRAFT_VERSION = 1

/** 落库的一次模拟报告：原样保留接口返回体，加一个保存时间用于展示 */
export interface SavedRunReport extends RunResponse {
  savedAt: string
}
export interface SavedSweepReport extends SweepResponse {
  savedAt: string
}

/** 多方案对比的一条快照（曲线 + 指标 + 红旗随草稿一起持久化） */
export interface SchemeSnapshot {
  id: string
  name: string
  kind: 'run' | 'sweep'
  configText: string
  metrics: Record<string, number | string>
  chart: ChartModel | null
  flags: BalanceFlag[]
  createdAt: string
}

/** 工作台整页状态（存进 config_text 信封） */
export interface WorkbenchSection {
  /** sim 配置 yaml 原文 */
  simConfig: string
  /** 来源标签，如「关键词重组：背叛 竞速」「预置：diceThrone」「手动编辑」 */
  sourceLabel: string
  /** 最近一次运行模拟报告 */
  run?: SavedRunReport | null
  /** 最近一次参数扫描报告 */
  sweep?: SavedSweepReport | null
  /** 多方案对比集合 */
  comparison?: SchemeSnapshot[]
}

/** 对话式设计的会话快照（存进 config_text 信封，刷新/换设备可续聊） */
export interface ConversationSection {
  /** 序列化后的 FlowState（flowEngine.normalizeFlow 负责容错还原） */
  state: FlowState
}

/** 统一草稿信封的解析结果 */
export interface DraftContent {
  board: StickyNote[]
  workbench?: WorkbenchSection
  conversation?: ConversationSection
}

/** 从云端草稿详情载入工作台的可编辑状态 */
export interface WorkbenchDraftState {
  /** 草稿 id；null 表示尚未落库，保存时新建 */
  id: number | null
  name: string
  sourceLabel: string
  gameText: string
  simConfig: string
  /** 原草稿的便签墙：工作台保存时原样带回，避免覆盖便签内容 */
  board: StickyNote[]
  run?: SavedRunReport | null
  sweep?: SavedSweepReport | null
  /** 从草稿恢复的多方案对比集合；缺省为空 */
  comparison?: SchemeSnapshot[]
}

interface DraftEnvelope {
  kind: string
  version: number
  board: StickyNote[]
  workbench?: WorkbenchSection
  conversation?: ConversationSection
}

function boardFromNotes(notes: unknown): StickyNote[] {
  if (!Array.isArray(notes)) return []
  // 复用 parseBoard 的字段归一化（颜色/形状/坐标容错），避免两处口径漂移
  return parseBoard(JSON.stringify({ kind: 'dicego-sticky-board', version: 2, notes }))
}

function asString(value: unknown): string {
  return typeof value === 'string' ? value : ''
}

function normalizeReport<T extends { md: string; json: string }>(raw: unknown, extra: (r: Record<string, unknown>) => Partial<T>): (T & { savedAt: string }) | null {
  if (!raw || typeof raw !== 'object') return null
  const r = raw as Record<string, unknown>
  if (typeof r.md !== 'string' || typeof r.json !== 'string') return null
  return {
    ...r,
    ...extra(r),
    md: r.md,
    json: r.json,
    savedAt: asString(r.savedAt),
  } as T & { savedAt: string }
}

function normalizeChart(raw: unknown): ChartModel | null {
  if (!raw || typeof raw !== 'object') return null
  const c = raw as Record<string, unknown>
  if (c.kind !== 'bars' && c.kind !== 'line') return null
  if (!Array.isArray(c.series)) return null
  const series = c.series.filter((s): s is Record<string, unknown> => !!s && typeof s === 'object')
    .map(s => ({
      name: asString(s.name),
      points: (Array.isArray(s.points) ? s.points : [])
        .filter((p): p is Record<string, unknown> => !!p && typeof p === 'object')
        .map(p => ({ label: asString(p.label), value: typeof p.value === 'number' ? p.value : 0 })),
    }))
  return { id: asString(c.id) || 'chart', title: asString(c.title), kind: c.kind, series }
}

function normalizeSchemes(raw: unknown): SchemeSnapshot[] {
  if (!Array.isArray(raw)) return []
  return raw.filter((s): s is Record<string, unknown> => !!s && typeof s === 'object').map((s, i) => ({
    id: asString(s.id) || `restored-${i}`,
    name: asString(s.name) || `方案 ${i + 1}`,
    kind: s.kind === 'sweep' ? 'sweep' : 'run',
    configText: asString(s.configText),
    metrics: (s.metrics && typeof s.metrics === 'object' ? s.metrics : {}) as Record<string, number | string>,
    chart: normalizeChart(s.chart),
    flags: (Array.isArray(s.flags) ? s.flags : []) as BalanceFlag[],
    createdAt: asString(s.createdAt),
  }))
}

function normalizeWorkbench(raw: unknown): WorkbenchSection | undefined {
  if (!raw || typeof raw !== 'object') return undefined
  const w = raw as Record<string, unknown>
  return {
    simConfig: asString(w.simConfig),
    sourceLabel: asString(w.sourceLabel) || '云端草稿',
    comparison: normalizeSchemes(w.comparison),
    run: 'run' in w ? normalizeReport<RunResponse>(w.run, (r) => ({
      result: (r.result && typeof r.result === 'object' ? r.result : {}) as Record<string, unknown>,
      seed: typeof r.seed === 'number' ? r.seed : 0,
      runs: typeof r.runs === 'number' ? r.runs : 0,
    })) : null,
    sweep: 'sweep' in w ? normalizeReport<SweepResponse>(w.sweep, (r) => ({
      rows: Array.isArray(r.rows) ? (r.rows as SweepResponse['rows']) : [],
    })) : null,
  }
}

/** 解析 config_text：新信封 / 旧便签信封 / 纯文本都能读 */
export function parseDraftContent(raw: string | null | undefined): DraftContent {
  if (!raw) return { board: [] }
  try {
    const data = JSON.parse(raw) as Partial<DraftEnvelope>
    if (data && data.kind === DRAFT_KIND && data.version === DRAFT_VERSION) {
      const restoredFlow = normalizeFlow(data.conversation)
      return {
        board: boardFromNotes(data.board),
        workbench: normalizeWorkbench(data.workbench),
        conversation: restoredFlow ? { state: restoredFlow } : undefined,
      }
    }
  } catch {
    // 非 JSON：走下面的旧数据兼容
  }
  // 旧数据：dicego-sticky-board JSON 或纯文本，parseBoard 都已覆盖
  return { board: parseBoard(raw) }
}

/** 序列化为 config_text 信封；workbench/conversation 省略即纯便签草稿 */
export function serializeDraftContent(input: {
  board: StickyNote[]
  workbench?: WorkbenchSection
  conversation?: ConversationSection
}): string {
  const envelope: DraftEnvelope = { kind: DRAFT_KIND, version: DRAFT_VERSION, board: input.board }
  if (input.workbench) envelope.workbench = input.workbench
  if (input.conversation) envelope.conversation = input.conversation
  return JSON.stringify(envelope)
}

/** 从云端草稿详情还原对话会话（供 index → DesignChatPanel 续聊）；无会话返回 null */
export function draftDetailToFlow(detail: {
  configText: string | null
}): FlowState | null {
  return parseDraftContent(detail.configText).conversation?.state ?? null
}

/** 从云端草稿详情还原工作台状态（供 index → WorkbenchPanel 传递） */
export function draftDetailToWorkbench(detail: {
  id: number
  name: string
  gameText: string | null
  configText: string | null
}): WorkbenchDraftState {
  const content = parseDraftContent(detail.configText)
  return {
    id: detail.id,
    name: detail.name,
    sourceLabel: content.workbench?.sourceLabel ?? '云端草稿',
    gameText: detail.gameText ?? '',
    simConfig: content.workbench?.simConfig ?? '',
    board: content.board,
    run: content.workbench?.run ?? null,
    sweep: content.workbench?.sweep ?? null,
    comparison: content.workbench?.comparison ?? [],
  }
}
