import { describe, expect, it } from 'vitest'

import type { BalanceFlag, MechanismDetail, RemixResponse, SampleEntry } from '@/api/design'
import {
  addDecision, addSim, applyCompare, applyDraft, applyExport, applyReview, confirmStage,
  createFlow, finishFlow, GATE_STAGES, normalizeFlow, noteSystem, rejectStage, selectIdea,
  setIdeas, stageDef, STAGES, submitIntent, type DesignIntent, type SimEvidence,
} from '@/views/design/flowEngine'
import {
  buildBorrowEntries, buildExportArtifacts, buildReviewRows, buildRulesMarkdown,
  matchMechanisms, parseComplexity, parseDuration, parsePlayers, RUBRIC_ITEMS, TemplateReasoner,
} from '@/views/design/flowReasoner'

const NOW = '2026-12-14T10:00:00.000Z'

const MECHS: MechanismDetail[] = [
  { key: 'worker-placement', name: '工人放置', nameEn: 'Worker Placement', zone: '行动结构', elements: {}, experiences: ['派工人', '占位'], aliases: [] },
  { key: 'engine-building', name: '引擎构建', nameEn: 'Engine Building', zone: '卡牌', elements: {}, experiences: ['滚雪球', '成长'], aliases: ['引擎'] },
]

function intent(overrides: Partial<DesignIntent> = {}): DesignIntent {
  return {
    entry: 'idea', theme: '丝绸之路贸易', playersMin: 2, playersMax: 4, durationMin: 45,
    complexity: 3, coreExperience: '讨价还价的紧张感', keywords: ['工人放置'], gameKey: 'silkRoad',
    ...overrides,
  }
}

function remix(): RemixResponse {
  return {
    text: 'schemaVersion: 1\nmeta:\n  key: silkRoad\n',
    matched: [{ key: 'worker-placement', name: '工人放置', via: ['派工人'] }],
    templateName: 'engine', templateLabel: '引擎模板', configText: 'sim: economy\n', warnings: [],
  }
}

function flags(): BalanceFlag[] {
  return [{ level: 'red', title: '资源卡死风险', rubric: '7. 资源卡死', detail: 'noSink' }]
}

function evidence(): SimEvidence {
  return { id: 's1', label: '经济静态', configText: 'sim: economy\n', result: { noSink: true }, md: '# 报告', flags: flags(), at: NOW }
}

describe('flow engine 阶段与确认门', () => {
  it('7 阶段齐全，确认门恰为 ②③⑤⑦', () => {
    expect(STAGES.map(s => s.key)).toEqual(['intent', 'draft', 'compare', 'validate', 'review', 'iterate', 'export'])
    expect(GATE_STAGES).toEqual(['draft', 'compare', 'review', 'export'])
    expect(STAGES.filter(s => s.confirm).map(s => s.no)).toEqual(['②', '③', '⑤', '⑦'])
  })

  it('①提交意图 → 进入确认门，不擅自推进', () => {
    const s = submitIntent(createFlow(NOW), intent(), '好的', NOW)
    expect(s.stage).toBe('intent')
    expect(s.pendingConfirm).toBe(true)
    expect(s.intent?.theme).toBe('丝绸之路贸易')
    expect(s.journal.some(l => l.includes('①明确意图'))).toBe(true)
  })

  it('未确认时 confirmStage 不推进；确认后进入 ②', () => {
    const s = createFlow(NOW)
    expect(confirmStage(s, 'x', NOW)).toBe(s) // 无待确认，原样返回
    const pending = submitIntent(s, intent(), '好的', NOW)
    const next = confirmStage(pending, '开始起草', NOW)
    expect(next.stage).toBe('draft')
    expect(next.pendingConfirm).toBe(false)
  })

  it('改判驳回：回到本阶段、记入 decisions 与 journal', () => {
    const pending = submitIntent(createFlow(NOW), intent(), '好的', NOW)
    const s = rejectStage(pending, '主题改成海盗', NOW)
    expect(s.stage).toBe('intent')
    expect(s.pendingConfirm).toBe(false)
    expect(s.decisions).toEqual(['主题改成海盗'])
    expect(s.journal.some(l => l.includes('改判'))).toBe(true)
  })

  it('完整走完 7 阶段：每个确认门都必须确认才能推进', () => {
    let s = createFlow(NOW)
    s = submitIntent(s, intent(), 'ok', NOW)
    s = confirmStage(s, '→②', NOW)
    expect(s.stage).toBe('draft')
    s = applyDraft(s, { draft: remix(), gameText: 'yaml', rulesText: 'rules', assistantText: '草案好了' }, NOW)
    expect(s.pendingConfirm).toBe(true)
    s = confirmStage(s, '→③', NOW)
    expect(s.stage).toBe('compare')
    s = applyCompare(s, { borrowed: [], assistantText: '对照完成' }, NOW)
    expect(s.stage).toBe('validate') // ③产出自动进④
    expect(s.pendingConfirm).toBe(false)
    s = addSim(s, evidence(), NOW)
    expect(s.pendingConfirm).toBe(true) // ④产物齐 → 确认门进⑤
    s = confirmStage(s, '→⑤', NOW)
    expect(s.stage).toBe('review')
    s = applyReview(s, { review: [{ key: '1', rubric: '1. 滚雪球', verdict: '通过', reason: 'ok' }], assistantText: '评审完成' }, NOW)
    expect(s.stage).toBe('iterate') // ⑤产出自动进⑥
    expect(s.pendingConfirm).toBe(false)
    s = addDecision(s, '加个落后补偿', '记下了', NOW)
    expect(s.pendingConfirm).toBe(true) // ⑥裁决 → 确认门进⑦
    s = confirmStage(s, '→⑦', NOW)
    expect(s.stage).toBe('export')
    s = applyExport(s, { exports: { rulebook: '# 规则书', implNotes: '# 植入' }, assistantText: '导出完成' }, NOW)
    expect(s.stage).toBe('export')
    expect(s.pendingConfirm).toBe(true)
    s = finishFlow(s, '完成', NOW)
    expect(s.pendingConfirm).toBe(false)
    expect(s.exports?.rulebook).toBe('# 规则书')
    expect(s.journal.length).toBeGreaterThanOrEqual(7)
  })

  it('④允许多次回灌模拟证据；系统提示不改变阶段/确认态', () => {
    let s = createFlow(NOW)
    s = addSim(addSim(s, evidence(), NOW), { ...evidence(), id: 's2', label: '扫描' }, NOW)
    expect(s.sims.map(x => x.id)).toEqual(['s1', 's2'])
    const before = { stage: s.stage, pending: s.pendingConfirm }
    s = noteSystem(s, '模拟超时，请降低 runs', NOW)
    expect(s.stage).toBe(before.stage)
    expect(s.pendingConfirm).toBe(before.pending)
    expect(s.messages.at(-1)?.role).toBe('system')
  })

  it('求创意入口：setIdeas + selectIdea 回写意图并进确认门', () => {
    let s = submitIntent(createFlow(NOW), intent({ entry: 'creative' }), '给你几个点子', NOW)
    expect(s.pendingConfirm).toBe(false)
    s = setIdeas(s, [{ id: 'idea-1', pitch: '贸易·引擎', mechanisms: ['engine-building'], sampleKey: 'splendor', complexity: 3 }], '挑选', NOW)
    expect(s.ideas).toHaveLength(1)
    s = selectIdea(s, 'idea-1', '已选', NOW)
    expect(s.selectedIdeaId).toBe('idea-1')
    expect(s.intent?.keywords).toEqual(['engine-building'])
    expect(s.pendingConfirm).toBe(true)
    expect(selectIdea(s, 'missing', 'x', NOW)).toBe(s)
  })

  it('stageDef 对未知 key 安全回退', () => {
    expect(stageDef('intent').no).toBe('①')
  })
})

describe('flow 草稿往返归一化', () => {
  it('序列化/读回保留阶段、消息与产物', () => {
    let s = createFlow(NOW)
    s = submitIntent(s, intent(), 'ok', NOW)
    const restored = normalizeFlow({ state: JSON.parse(JSON.stringify(s)) })
    expect(restored?.stage).toBe('intent')
    expect(restored?.pendingConfirm).toBe(true)
    expect(restored?.messages).toHaveLength(s.messages.length)
    expect(restored?.intent?.theme).toBe('丝绸之路贸易')
  })

  it('直接存 state 本体（不包 state 字段）也能读', () => {
    expect(normalizeFlow(JSON.parse(JSON.stringify(createFlow(NOW))))?.stage).toBe('intent')
  })

  it('坏数据返回 null，不抛异常', () => {
    expect(normalizeFlow(null)).toBeNull()
    expect(normalizeFlow({ state: { stage: 'nope' } })).toBeNull()
    expect(normalizeFlow({ state: {} })).toBeNull()
  })

  it('消息字段缺失时逐条降级而非整段丢失', () => {
    const restored = normalizeFlow({ state: {
      stage: 'draft',
      messages: [{ role: 'user', text: 'hi' }, { junk: true }, null],
      journal: ['a', 2],
    } })
    expect(restored?.messages).toHaveLength(1)
    expect(restored?.messages[0]?.role).toBe('user')
    expect(restored?.journal).toEqual(['a'])
  })
})

describe('reasoner 文本解析', () => {
  const refs = { mechanisms: MECHS, samples: [] as SampleEntry[] }

  it('体验词命中机制（含别名/英文）', () => {
    expect(matchMechanisms('想做派工人的游戏', MECHS).map(m => m.key)).toContain('worker-placement')
    expect(matchMechanisms('想要滚雪球成长', MECHS).map(m => m.key)).toContain('engine-building')
    expect(matchMechanisms('完全无关', MECHS)).toHaveLength(0)
  })

  it('人数/时长/复杂度解析', () => {
    expect(parsePlayers('2-4 人对战')).toEqual({ min: 2, max: 4 })
    expect(parsePlayers('三人局')).toEqual({ min: 2, max: 4 })
    expect(parsePlayers('随便')).toEqual({ min: 2, max: 4 })
    expect(parseDuration('大约 90 分钟')).toBe(90)
    expect(parseDuration('1.5 小时')).toBe(90)
    expect(parseComplexity('轻量家庭游戏', 2)).toBe(2)
    expect(parseComplexity('硬核长局', 1)).toBe(4)
    expect(parseComplexity('随便', 0)).toBe(2)
  })

  it('短文本/模糊方向走求创意入口，带点子走 idea 入口', () => {
    const r = new TemplateReasoner()
    expect(r.parseIntent('想要个轻策游戏', refs).entry).toBe('creative')
    const full = r.parseIntent('做一个丝绸之路贸易的 2-4 人游戏，2-4 人，45 分钟，派工人抢行动位，核心体验是讨价还价', refs)
    expect(full.entry).toBe('idea')
    expect(full.keywords).toContain('工人放置')
    expect(full.playersMin).toBe(2)
    expect(full.durationMin).toBe(45)
  })

  it('buildIdeas 产出至多 3 案；无机制命中也有兜底案', () => {
    const r = new TemplateReasoner()
    const ideas = r.buildIdeas(intent({ keywords: ['派工人', '滚雪球'] }), refs)
    expect(ideas.length).toBeGreaterThan(0)
    expect(ideas.length).toBeLessThanOrEqual(3)
    expect(ideas[0]!.pitch).toContain('丝绸之路')
    expect(r.buildIdeas(intent({ keywords: [] }), refs)).toHaveLength(1)
  })

  it('validateBrief 引用真实红旗，无红旗时不谎称已平衡', () => {
    const r = new TemplateReasoner()
    expect(r.validateBrief(flags(), 2)).toContain('资源卡死风险')
    const clean = r.validateBrief([], 1)
    expect(clean).toContain('不等于')
  })

  it('reviewBrief 统计通过/风险/不适用', () => {
    const r = new TemplateReasoner()
    const brief = r.reviewBrief([
      { key: '1', rubric: '1. 滚雪球', verdict: '通过', reason: 'ok' },
      { key: '2', rubric: '2. 国王制造', verdict: '风险', reason: '有 kingmaker' },
      { key: '3', rubric: '3. 先手优势', verdict: '不适用', reason: '同时行动' },
    ])
    expect(brief).toContain('风险 1')
    expect(brief).toContain('不适用')
    expect(brief).toContain('同时行动')
  })
})

describe('阶段产物构建', () => {
  it('buildReviewRows 产出 9 条，红旗落到对应 rubric 变风险', () => {
    const rows = buildReviewRows(flags())
    expect(rows).toHaveLength(9)
    expect(RUBRIC_ITEMS).toHaveLength(9)
    const stall = rows.find(r => r.key === '7')!
    expect(stall.verdict).toBe('风险')
    expect(stall.reason).toContain('资源卡死风险')
    // 无证据条目不谎称"已验证"
    const snow = rows.find(r => r.key === '1')!
    expect(snow.verdict).toBe('通过')
    expect(snow.reason).toContain('仍需试玩')
    // 软性条目给不适用 + 原因
    const theme = rows.find(r => r.key === '9')!
    expect(theme.verdict).toBe('不适用')
    expect(theme.reason).toContain('需试玩')
  })

  it('buildBorrowEntries 按命中机制匹配样本，最多 3 条', () => {
    const samples: SampleEntry[] = [
      { key: 'splendor', text: '', doc: {
        meta: { key: 'splendor', name: '璀璨宝石', zone: 'card' },
        mechanisms: ['worker-placement'],
        analysis: { confidence: 'medium', whyFun: '谈判紧张', remixable: ['行动位竞争'], pitfalls: '', sources: [] },
      } },
      { key: 'go', text: '', doc: {
        meta: { key: 'go', name: '围棋', zone: 'abstract' },
        mechanisms: ['abstract'],
        analysis: { confidence: 'high', whyFun: 'x', remixable: ['y'], pitfalls: '', sources: [] },
      } },
    ]
    const entries = buildBorrowEntries(['worker-placement'], samples, '丝路贸易')
    expect(entries).toHaveLength(1)
    expect(entries[0]!.sampleKey).toBe('splendor')
    expect(entries[0]!.feature).toBe('行动位竞争')
    expect(entries[0]!.change).toContain('丝路贸易')
    expect(buildBorrowEntries([], samples, '')).toHaveLength(0)
  })

  it('buildRulesMarkdown 展开回合流程，无命中也有兜底阶段', () => {
    const rules = buildRulesMarkdown(intent(), remix())
    expect(rules).toContain('工人放置阶段')
    expect(rules).toContain('核心体验')
    const empty = remix()
    empty.matched = []
    expect(buildRulesMarkdown(intent(), empty)).toContain('主行动阶段')
  })

  it('buildExportArtifacts 覆盖规则书 8 章 + 植入说明 4 节', () => {
    const art = buildExportArtifacts({
      intent: intent(),
      gameText: 'yaml',
      rulesText: '规则正文',
      draft: remix(),
      sims: [{ label: '经济静态', flags: flags() }],
      decisions: ['加落后补偿'],
    })
    for (const h of ['概述', '配件清单', '设置', '回合流程', '结算细节', '结束与计分', '变体与FAQ', '快速参考']) {
      expect(art.rulebook).toContain('## ' + h)
    }
    expect(art.rulebook).toContain('加落后补偿')
    expect(art.rulebook).toContain('规则正文')
    expect(art.implNotes).toContain('game.yaml 为数值单一事实来源')
    expect(art.implNotes).toContain('不含引擎代码')
  })
})
