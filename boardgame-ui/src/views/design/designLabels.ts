/**
 * 设计工作台「人话化」映射层。
 *
 * 目的：界面上不再向普通用户暴露机制 key、rubric 编号、模拟字段名等代码符号。
 * 数据契约（game.yaml / configText / 草稿信封）一个字不改——本文件只负责「显示翻译」，
 * 所有函数都带兜底：查不到就回退原文，绝不因缺映射导致空内容。
 *
 * 机制中文名不在这里硬编码：它来自机制库下发的 MechanismDetail.name（单一事实来源）。
 */
import type { MechanismDetail } from '@/api/design'

/** 模拟类型 → 人话 */
const SIM_LABELS: Record<string, string> = {
  dice: '骰子概率',
  cards: '抽卡概率',
  economy: '经济循环',
  conflict: '对抗战斗',
  scoring: '计分分布',
  hand: '手牌目标',
}
export function simLabel(key: string): string {
  return SIM_LABELS[key] ?? key
}

/** rubric 编号（如「7. 资源卡死」）→ 去掉编号的人话标题 */
export function rubricLabel(rubric: string | undefined): string {
  if (!rubric) return ''
  return rubric.replace(/^\d+\.\s*/, '')
}

/** 模拟结果指标 key → 人话；未登记时回退原 key */
const METRIC_LABELS: Record<string, string> = {
  totalVp: '总胜利点',
  attackerWinRate: '进攻方胜率',
  defenderWinRate: '防守方胜率',
  drawRate: '平局率',
  meanRounds: '平均回合数',
  probability: '命中概率',
  exactProbability: '精确概率',
  mcProbability: '模拟概率',
  anyRate: '任一目标达成率',
  expectedCount: '期望数量',
  expectedDrawsToFirst: '首次达成所需抽数',
  mean: '平均值',
  meanCompleted: '平均完成数',
  stalled: '是否停摆',
  stallFromTurn: '停摆起始回合',
  noSink: '无消耗口资源',
  netFlow: '资源净流入',
  winRates: '各方胜率',
  sourceShare: '得分来源占比',
  targetRates: '目标完成率',
  value: '取值',
  winner: '胜方',
}
export function metricLabel(key: string): string {
  return METRIC_LABELS[key] ?? key
}

/** 把一组指标 key 翻译成人话，保留原值 */
export function humanizeMetrics(entries: Array<[string, number | string]>): Array<[string, number | string]> {
  return entries.map(([key, value]) => [metricLabel(key), value])
}

/** 机制 key → 机制库里的中文名；库里没有则回退 key */
export function mechanismLabel(key: string, mechanisms: MechanismDetail[]): string {
  return mechanisms.find((m) => m.key === key)?.name ?? key
}

/** 一组机制 key → 中文名数组 */
export function mechanismLabels(keys: string[], mechanisms: MechanismDetail[]): string[] {
  return keys.map((k) => mechanismLabel(k, mechanisms))
}

/** game.yaml 的人话概览：名称 / 人数 / 时长 / 机制 / 回合阶段 */
export interface GameOverview {
  name: string
  players: string
  duration: string
  mechanisms: string[]
  phases: string[]
}

/**
 * 从 game.yaml 文本里提取概览。用行级正则而非 YAML 解析器，
 * 避免为显示目的引入依赖；字段缺失时留空，交给调用方回退。
 */
export function gameOverview(gameText: string, mechanisms: MechanismDetail[]): GameOverview {
  const line = (key: string): string => {
    const m = gameText.match(new RegExp(`^\\s*${key}:\\s*(.+)$`, 'm'))
    return m?.[1]?.trim() ?? ''
  }
  const block = (key: string): string[] => {
    const m = gameText.match(new RegExp(`^\\s*${key}:\\s*\\n((?:\\s*-\\s*.+\\n?)*)`, 'm'))
    if (!m) return []
    return m[1].split('\n').map((s) => s.replace(/^\s*-\s*/, '').trim()).filter(Boolean)
  }
  const min = line('min')
  const max = line('max')
  const players = min || max ? `${min || '?'}–${max || '?'} 人` : ''
  const durationMin = line('durationMin')
  const duration = durationMin ? `约 ${durationMin} 分钟` : ''
  // 阶段名：找到 phases: 后逐行扫描，收集其下 name: 行，遇到同级/更浅的键即停
  const phaseNames: string[] = []
  const lines = gameText.split('\n')
  const phasesAt = lines.findIndex((l) => /^\s*phases:\s*$/.test(l))
  if (phasesAt >= 0) {
    const baseIndent = lines[phasesAt]!.match(/^\s*/)?.[0].length ?? 0
    for (let i = phasesAt + 1; i < lines.length; i++) {
      const raw = lines[i]!
      const indent = raw.match(/^\s*/)?.[0].length ?? 0
      if (raw.trim() && indent <= baseIndent) break
      const nameMatch = raw.match(/^\s+name:\s*(.+)$/)
      if (nameMatch) phaseNames.push(nameMatch[1].trim())
    }
  }
  return {
    name: line('name'),
    players,
    duration,
    mechanisms: mechanismLabels(block('mechanisms'), mechanisms),
    phases: phaseNames,
  }
}

/**
 * 服务端 assembleGame 的警告 → 人话。
 * 这三条文案在 boardgame-design/src/assemble.ts 里是固定模板，这里按模板定向翻译；
 * 匹配不上就原样返回，绝不因翻译吞掉信息。机制 key 仍走机制库中文名，不在前端硬编码。
 */
export function humanizeWarning(warning: string, mechanisms: MechanismDetail[] = []): string {
  // ① 关键词无命中、回退到 set-collection：机制 key → 中文名
  if (warning.includes('关键词无命中') && warning.includes('set-collection')) {
    const name = mechanismLabel('set-collection', mechanisms)
    const friendly = name === 'set-collection' ? '默认收集玩法' : name
    return `没找到匹配的机制，已用「${friendly}」作为起点。换个说法或补充体验词再试试。`
  }
  // ② 数值模板「X」(technicalKey)，仅为起点，非平衡结论 → 去掉括号里的技术 key
  const numeric = warning.match(/^数值模板「(.+?)」\((.+?)\)，仅为起点，非平衡结论$/)
  if (numeric) {
    return `数值用「${numeric[1]}」这套通用模板作起点，可用来试跑经济循环，但不代表平衡结论。`
  }
  // ③ key「xxx」非 camelCase，已回退为 yyy → 内部校验，翻译且不暴露回退值
  const keyWarn = warning.match(/^key「(.+?)」非 camelCase，已回退为 .+$/)
  if (keyWarn) {
    return `方案标识「${keyWarn[1]}」不符合命名格式，已自动调整。`
  }
  return warning
}

/** 草稿来源标签：去掉尾部的英文模板 key，兼容旧草稿里存的「… · hidden-info」 */
export function humanizeSourceLabel(label: string): string {
  return label.replace(/\s*·\s*[a-z][a-zA-Z0-9-]*\s*$/, '')
}
