/**
 * Reasoner 适配器（P3）：把阶段上下文转成 assistant 话术与产物的「推理层」。
 *
 * 项目当前没有 LLM 服务（原 spec 明确把网页 AI 设计推迟），因此默认走 TemplateReasoner：
 * 纯确定性、可离线、可单测，且每一句论断都来自真实数据（命中机制 / 样本 / 模拟红旗），
 * 不编造平衡结论。将来接 LLM 只需实现同一接口注入面板，状态机与确认门语义不变。
 */
import type { BalanceFlag, MechanismDetail, RemixResponse, SampleEntry } from '@/api/design'
import type { BorrowEntry, DesignIntent, IdeaOption, ReviewRow, StageKey } from './flowEngine'
import { stageDef } from './flowEngine'

/** 推理层接口：阶段 → 话术/产物。异步签名预留 LLM 调用。 */
export interface Reasoner {
  /** ①带点子：把自由文本解析成结构化意图 */
  parseIntent(text: string, refs: { mechanisms: MechanismDetail[]; samples: SampleEntry[] }): DesignIntent
  /** ①求创意：从机制库 + 样本生成 2~3 个候选案 */
  buildIdeas(intent: DesignIntent, refs: { mechanisms: MechanismDetail[]; samples: SampleEntry[] }): IdeaOption[]
  /** ②起草完成的话术 */
  draftBrief(draft: RemixResponse, intent: DesignIntent): string
  /** ③样本对照完成的话术 */
  compareBrief(borrowed: BorrowEntry[]): string
  /** ④数值验证完成的话术（引用红旗，不编造） */
  validateBrief(flags: BalanceFlag[], simCount: number): string
  /** ⑤评审完成的话术 */
  reviewBrief(review: ReviewRow[]): string
  /** ⑥迭代确认话术 */
  iterateBrief(decision: string): string
  /** ⑦导出完成的话术 */
  exportBrief(): string
  /** 确认门推进到某阶段时的引导语 */
  gatePrompt(stage: StageKey, state: GateContext): string
}

export interface GateContext {
  intent: DesignIntent | null
  draft: RemixResponse | null
  simCount: number
  flags: BalanceFlag[]
  review: ReviewRow[]
}

/* ==================== 工具函数（导出供测试） ==================== */

/** 机制名 / 别名 / 体验词命中：用于从自由文本识别主导机制候选 */
export function matchMechanisms(text: string, mechanisms: MechanismDetail[]): MechanismDetail[] {
  const lower = text.toLowerCase()
  const scored = mechanisms.map((m) => {
    const terms = [m.name, m.nameEn, ...(m.aliases ?? []), ...(m.experiences ?? [])].filter(Boolean)
    const hits = terms.filter(t => lower.includes(String(t).toLowerCase()))
    return { m, score: hits.length, hits }
  })
  return scored.filter(x => x.score > 0).sort((a, b) => b.score - a.score).map(x => x.m)
}

/** 从文本抽人数：支持「2-4 人」「3人」「四人」「2~4人」 */
export function parsePlayers(text: string): { min: number; max: number } {
  const range = text.match(/(\d)\s*[-~～至到]\s*(\d)\s*人/)
  if (range) return { min: Number(range[1]), max: Number(range[2]) }
  const single = text.match(/(\d)\s*人/)
  if (single) {
    const n = Number(single[1])
    return { min: Math.max(2, n - 1), max: Math.max(2, n + 1) }
  }
  const cn: Record<string, number> = { 二: 2, 两: 2, 三: 3, 四: 4, 五: 5, 六: 6 }
  const cnMatch = text.match(/([二两三四五六])\s*人/)
  if (cnMatch) {
    const n = cn[cnMatch[1]!] ?? 4
    return { min: Math.max(2, n - 1), max: n + 1 }
  }
  return { min: 2, max: 4 }
}

/** 从文本抽时长（分钟/小时），缺省 30 */
export function parseDuration(text: string): number {
  const min = text.match(/(\d+)\s*分钟/)
  if (min) return Math.min(240, Number(min[1]))
  const hour = text.match(/(\d+(?:\.\d+)?)\s*小时/)
  if (hour) return Math.min(240, Math.round(Number(hour[1]) * 60))
  return 30
}

/** 复杂度：直接说「复杂度 4」优先，否则按线索词与机制数估计（1~5） */
export function parseComplexity(text: string, mechCount: number): number {
  const explicit = text.match(/复杂度\s*([1-5])/)
  if (explicit) return Number(explicit[1])
  const light = /轻量|轻松|家庭|派对|亲子|简单/.test(text)
  const heavy = /重度|硬核|策略深度|复杂|长局/.test(text)
  if (heavy) return 4
  if (light) return 2
  return Math.min(5, Math.max(1, 2 + mechCount))
}

/** 求创意时挑机制的辅助：按体验词覆盖挑前 N 个（prefer 分区命中） */
function pickIdeaMechanisms(mechs: MechanismDetail[], want: string[], n: number): MechanismDetail[] {
  const wantSet = new Set(want.map(w => w.toLowerCase()))
  const scored = mechs.map(m => {
    const terms = [m.name, m.nameEn, ...(m.aliases ?? []), ...(m.experiences ?? [])]
    const hit = terms.filter(t => wantSet.has(String(t).toLowerCase())).length
    return { m, hit }
  }).filter(x => x.hit > 0).sort((a, b) => b.hit - a.hit)
  return scored.slice(0, n).map(x => x.m)
}

/* ==================== 模板 Reasoner ==================== */

export class TemplateReasoner implements Reasoner {
  parseIntent(text: string, refs: { mechanisms: MechanismDetail[]; samples: SampleEntry[] }): DesignIntent {
    const trimmed = text.trim()
    const mechs = matchMechanisms(trimmed, refs.mechanisms)
    const players = parsePlayers(trimmed)
    const durationMin = parseDuration(trimmed)
    const creative = /出创意|想几个|给点 idea|帮我想|没想好|不知道做|求创意|随便|来点点子/i.test(trimmed)
      || trimmed.length < 8
    // 主题：取第一句（截断 40 字），避免整段Echo
    const firstSentence = trimmed.split(/[。！？\n]/)[0]!.slice(0, 40) || trimmed.slice(0, 40)
    const keywords = [...new Set([
      ...mechs.map(m => m.name),
      ...trimmed.match(/[贸易|探险|太空|海盗|城市建设|竞争|合作|推理|阵营|竞速|卡牌|骰子|工人|板块|拍卖|交易]/g) ?? [],
    ])].slice(0, 8)
    // key：从主题抽取 camelCase ascii，失败回退 newGame
    const ascii = firstSentence.match(/[a-zA-Z][a-zA-Z0-9]{1,20}/)?.[0]
    const gameKey = ascii && /^[a-z]/.test(ascii) ? ascii : 'newGame'
    return {
      entry: creative ? 'creative' : 'idea',
      theme: firstSentence,
      playersMin: players.min,
      playersMax: players.max,
      durationMin,
      complexity: parseComplexity(trimmed, mechs.length),
      coreExperience: trimmed.length > 40 ? trimmed.slice(0, 120) : trimmed,
      keywords,
      gameKey,
    }
  }

  buildIdeas(intent: DesignIntent, refs: { mechanisms: MechanismDetail[]; samples: SampleEntry[] }): IdeaOption[] {
    const picked = pickIdeaMechanisms(refs.mechanisms, intent.keywords, 3)
    if (picked.length === 0) {
      return [{
        id: 'idea-1',
        pitch: `${intent.theme || '原创主题'} · 轻策合作`,
        mechanisms: ['set-collection'],
        sampleKey: refs.samples[0]?.key ?? '',
        complexity: intent.complexity,
      }]
    }
    return picked.map((m, i) => {
      const sample = refs.samples.find(s => (s.doc.mechanisms ?? []).includes(m.key))
      return {
        id: `idea-${i + 1}`,
        pitch: `${intent.theme || '原创主题'} · ${m.name}主线`,
        mechanisms: [m.key, ...(picked[i + 1] ? [picked[i + 1]!.key] : [])],
        sampleKey: sample?.key ?? '',
        complexity: Math.min(5, intent.complexity + (i === 0 ? 0 : 1)),
      }
    })
  }

  draftBrief(draft: RemixResponse, intent: DesignIntent): string {
    const mechs = draft.matched.map(m => `${m.name}（线索：${m.via.join('、')}）`).join('、')
    const flags = draft.warnings.filter(w => !w.includes('数值模板') && !w.includes('key'))
    return [
      `②已按「${intent.theme}」起草 game.yaml + rules.md，机制命中：${mechs || '无匹配，回退到收集类模板'}。`,
      `数值模板「${draft.templateLabel}」只作为后续模拟的起点，不是平衡结论。`,
      ...flags,
      '',
      '草案放在右侧「产物」里可展开查看。确认后进③样本对照；想改主题/机制请先说改判。',
    ].filter(Boolean).join('\n')
  }

  compareBrief(borrowed: BorrowEntry[]): string {
    if (borrowed.length === 0) {
      return '③样本库里没有可直接对应的成熟样本，这一版按原创结构推进，不强行套样本。确认后进④数值验证。'
    }
    const lines = borrowed.map(b => `- ${b.sampleName}：借「${b.feature}」→ 本作改为「${b.change}」；理由：${b.reason}`)
    return ['③样本对照（借鉴只取结构/机制，不照搬原文与美术）：', ...lines, '', '确认后进④数值验证。'].join('\n')
  }

  validateBrief(flags: BalanceFlag[], simCount: number): string {
    const red = flags.filter(f => f.level === 'red')
    const amber = flags.filter(f => f.level === 'amber')
    const parts = [
      `④已按配置驱动跑完 ${simCount} 组模拟（固定种子、报告含 seed/runs，可复现）。`,
    ]
    if (red.length) parts.push(`高优先级红旗 ${red.length} 条：${red.map(f => `${f.title}（${f.rubric ?? '未分类'}）`).join('、')}。`)
    if (amber.length) parts.push(`需关注 ${amber.length} 条：${amber.map(f => f.title).join('、')}。`)
    if (!flags.length) parts.push('本次模拟未触发自动红旗；这不等于「已平衡」，⑤仍会逐条人工过一遍评审清单。')
    parts.push('红旗明细见右侧产物与报告里的「平衡红旗」段。')
    parts.push('可继续补跑模拟（经济两层 / 参数扫描 / 计分 / 手牌）；够了就说「进评审」。')
    return parts.join('\n')
  }

  reviewBrief(review: ReviewRow[]): string {
    const risks = review.filter(r => r.verdict === '风险')
    const na = review.filter(r => r.verdict === '不适用')
    return [
      `⑤已按评审清单逐条过完 9 项：通过 ${review.length - risks.length - na.length} / 风险 ${risks.length} / 不适用 ${na.length}。`,
      risks.length ? `风险项：${risks.map(r => `${r.rubric}（${r.reason}）`).join('；')}。建议回②改规则后重跑受影响模拟。` : '未发现红灯项。',
      ...na.map(r => `${r.rubric} 不适用：${r.reason}`),
      '',
      '确认后进⑥迭代；若要把风险项改掉，直接说你的裁决。',
    ].filter(Boolean).join('\n')
  }

  iterateBrief(decision: string): string {
    return `⑥已记下你的裁决：「${decision}」。迭代理由同步写进设计日志；可以一次给多条，也可以说「导出」。`
  }

  exportBrief(): string {
    return '⑦已生成实体规则书与平台植入说明（初稿）。规则书面向第一次开盒的玩家可照着玩；平台说明不含引擎代码。确认后可一键送入模拟工作台继续打磨数值，或存成草稿。'
  }

  gatePrompt(stage: StageKey, ctx: GateContext): string {
    const def = stageDef(stage)
    switch (stage) {
      case 'draft':
        return `进入 ${def.no}${def.title} 前请确认：上面这份草案（机制 ${ctx.draft?.matched.map(m => m.name).join('、') || '模板回退'}）可以继续作为基线吗？确认后我会起草 game.yaml + rules.md。`
      case 'compare':
        return `进入 ${def.no}${def.title} 前请确认：允许我对照样本库、把可借鉴特征写进设计日志吗？`
      case 'review':
        return `进入 ${def.no}${def.title} 前请确认：${ctx.simCount} 组模拟证据（红旗 ${ctx.flags.length} 条）够用来做评审了吗？不够可以先补跑。`
      case 'export':
        return `进入 ${def.no}${def.title} 前请确认：评审结论（风险 ${ctx.review.filter(r => r.verdict === '风险').length} 项）与你的裁决都已纳入，可以导出了吗？`
      default:
        return `准备进入 ${def.no}${def.title}：${def.hint}`
    }
  }
}

/* ==================== 阶段产物构建（纯函数，供面板/测试共用） ==================== */

/** 评审清单 9 条：key 与 flags.ts 的 rubric 前缀对齐（1./3./5./6./7./8.） */
export const RUBRIC_ITEMS: Array<{ key: string; rubric: string; title: string; check: string }> = [
  { key: '1', rubric: '1. 滚雪球', title: '滚雪球', check: '领先者优势是否自我放大' },
  { key: '2', rubric: '2. 国王制造', title: '国王制造', check: '无望玩家能否决定谁赢' },
  { key: '3', rubric: '3. 先手优势', title: '先手优势', check: '先手是否恒占优、有无补偿' },
  { key: '4', rubric: '4. downtime', title: '等待时间', check: '他人回合时是否有事做' },
  { key: '5', rubric: '5. 分析瘫痪', title: '分析瘫痪', check: '单回合选项是否组合爆炸' },
  { key: '6', rubric: '6. 人数缩放', title: '人数缩放', check: '人数区间两端机制是否都成立' },
  { key: '7', rubric: '7. 资源卡死', title: '资源卡死', check: '会不会陷入买不起→无产出的死循环' },
  { key: '8', rubric: '8. 随机性淹没决策', title: '随机性淹没决策', check: '运气占比是否超过复杂度预期' },
  { key: '9', rubric: '9. 主题与机制脱节', title: '主题与机制脱节', check: '换掉主题名词游戏还成立吗' },
]

/**
 * 由模拟红旗生成 9 条评审：有 flags 落到该条 → 风险（引用红旗），否则「通过（待试玩）」，
 * 主题/等待时间类无数值证据 → 不适用并说明原因。绝不把「没跑出红旗」说成"已验证平衡"。
 */
export function buildReviewRows(flags: BalanceFlag[], mechanisms: string[] = []): ReviewRow[] {
  return RUBRIC_ITEMS.map((item) => {
    const hits = flags.filter(f => f.rubric?.startsWith(item.key + '.') || (f.rubric ?? '').startsWith(item.rubric))
    if (hits.length > 0) {
      return {
        key: item.key,
        rubric: item.rubric,
        verdict: '风险' as const,
        reason: hits.map(h => `${h.title}：${h.detail}`).join('；'),
      }
    }
    // 无数值证据的软性条目：明示不适用原因，不空跳过
    if (item.key === '9') {
      return { key: item.key, rubric: item.rubric, verdict: '不适用' as const, reason: '主题契合度需试玩访谈判断，模拟无法取证' }
    }
    if (item.key === '4' && !mechanisms.some(m => /同时|同步|反应/.test(m))) {
      return { key: item.key, rubric: item.rubric, verdict: '不适用' as const, reason: '当前草案未含同时行动/反应窗口机制，等待时间需实测桌边体验' }
    }
    return {
      key: item.key,
      rubric: item.rubric,
      verdict: '通过' as const,
      reason: `本次模拟未触发该条红旗；仍需试玩验证（检查点：${item.check}）`,
    }
  })
}

/** ③样本对照：用草案命中机制匹配样本，产出「借鉴什么/改了什么/为什么」 */
export function buildBorrowEntries(
  matchedMechanisms: string[],
  samples: SampleEntry[],
  theme: string,
): BorrowEntry[] {
  const wanted = new Set(matchedMechanisms)
  const entries: BorrowEntry[] = []
  for (const s of samples) {
    const mechs: string[] = s.doc.mechanisms ?? []
    if (!mechs.some(m => wanted.has(m))) continue
    const remixable: string[] = s.doc.analysis?.remixable ?? []
    const feature = remixable[0] ?? `机制组合：${mechs.join('、')}`
    entries.push({
      sampleKey: s.key,
      sampleName: s.doc.meta.name ?? s.key,
      feature,
      change: `移植到「${theme || '本作'} 主题，按 ${s.doc.meta.players?.min ?? 2}-${s.doc.meta.players?.max ?? 4} 人规模调整`,
      reason: s.doc.analysis?.whyFun ?? '该机制在本作核心体验中可复用',
    })
    if (entries.length >= 3) break
  }
  return entries
}

/** rules.md：把结构化草案 + 意图展开成可读的回合流程散文（初稿，待人工打磨） */
export function buildRulesMarkdown(intent: DesignIntent, draft: RemixResponse): string {
  const phases = draft.matched.length
    ? draft.matched.map((m, i) => `${i + 1}. **${m.name}阶段**：围绕「${m.name}」做一次选择（线索：${m.via.join('、')}），更新状态后进入下一阶段。`)
    : ['1. **主行动阶段**：选择一个行动，更新状态后进入下一阶段。']
  return [
    `# ${intent.theme || '新游戏'} · 规则草案`,
    '',
    '> 由对话式设计工作台自动生成的结构化初稿；数值以 game.yaml 为单一事实来源。',
    '',
    '## 概述',
    `${intent.playersMin}-${intent.playersMax} 人，约 ${intent.durationMin} 分钟，复杂度 ${intent.complexity}/5。核心体验：${intent.coreExperience || '待明确'}。`,
    '',
    '## 回合流程',
    ...phases,
    '',
    '## 结束与计分',
    '终局触发与计分来源见 game.yaml 的 subsystems.scoring；未配置时需在迭代阶段补充。',
    '',
    '## 待补',
    '- 结算细节（同时发生怎么算、平局判定）',
    '- 变体与人数缩放规则',
  ].join('\n')
}

/** ⑦导出：规则书骨架按 rulebook-template.md 的 8 个一级章节，数值只引用已有产物 */
export function buildExportArtifacts(state: {
  intent: DesignIntent | null
  gameText: string
  rulesText: string
  draft: RemixResponse | null
  sims: Array<{ label: string; flags: BalanceFlag[] }>
  decisions: string[]
}): { rulebook: string; implNotes: string } {
  const i = state.intent
  const name = i?.theme || '新游戏'
  const risks = state.sims.flatMap(s => s.flags).filter(f => f.level === 'red')
  const rulebook = [
    `# 《${name}》规则书（草稿 · 待试玩确认）`,
    '',
    '## 概述',
    `${i?.playersMin ?? 2}-${i?.playersMax ?? 4} 人，约 ${i?.durationMin ?? 30} 分钟。核心体验：${i?.coreExperience || '待明确'}。`,
    '',
    '## 配件清单',
    '（数量以 game.yaml components 为准，逐项精确到 ×N；此处初稿不另造数值）',
    '',
    '## 设置',
    '1. 展开版图与资源供给；2. 每位玩家按 game.yaml 起始设置领取组件；3. 决定起始玩家。',
    '',
    '## 回合流程',
    state.rulesText || '（见规则草案）',
    '',
    '## 结算细节',
    '同时结算、冲突判定与平局规则需在试玩后补齐，禁止散落在回合流程里。',
    '',
    '## 结束与计分',
    '终局触发与计分来源以 game.yaml subsystems.scoring 为准。',
    '',
    '## 变体与FAQ',
    state.decisions.length ? state.decisions.map(d => `- 裁决：${d}`).join('\n') : '首版暂无，试玩后补充，不编造。',
    '',
    '## 快速参考',
    `主导机制：${state.draft?.matched.map(m => m.name).join('、') || '收集类'}；模拟证据 ${state.sims.length} 组；未解红旗 ${risks.length} 条。`,
    '',
  ].join('\n')
  const implNotes = [
    `# ${name} · 平台植入说明（初稿）`,
    '',
    '## 结构化输入',
    'game.yaml 为数值单一事实来源；房间/座位/WS 协议复用现有 game-common 层，本说明不含引擎代码。',
    '',
    '## 子系统语义',
    (state.draft?.matched.map(m => `- ${m.name}（${m.key}）：${m.via.join('、')}`) ?? ['- 无命中机制，回退收集类']).join('\n'),
    '',
    '## 随机模型与证据',
    state.sims.length ? state.sims.map(s => `- ${s.label}：报告已存 sims/，红旗 ${s.flags.length} 条`).join('\n') : '- 尚未跑模拟，平衡论断无证据。',
    '',
    '## 回合阶段对接',
    '按 game.yaml turnStructure.phases 顺序实现阶段机；具体行动类型映射待独立项目完成。',
  ].join('\n')
  return { rulebook, implNotes }
}

/** 默认单例；面板可在测试或将来接 LLM 时替换 */
export const reasoner: Reasoner = new TemplateReasoner()
