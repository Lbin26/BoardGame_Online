import { describe, expect, it } from 'vitest'

import {
  draftDetailToFlow,
  draftDetailToWorkbench,
  parseDraftContent,
  serializeDraftContent,
  type WorkbenchSection,
} from '@/views/design/draftContent'
import { serializeBoard, type StickyNote } from '@/views/design/stickyBoard'
import { createFlow, submitIntent, type DesignIntent } from '@/views/design/flowEngine'

const notes: StickyNote[] = [
  { id: 'a', text: '组件：卡牌', color: 'blue', shape: 'square', x: 12, y: 34 },
]

const workbench: WorkbenchSection = {
  simConfig: 'sim: economy\nruns: 100\n',
  sourceLabel: '关键词重组：有限信息',
  run: { result: { vp: 3 }, md: '# 报告', json: '{}', seed: 42, runs: 100, savedAt: 'ts' },
  sweep: { rows: [{ value: 3, result: { vp: 1 } }], md: '# 扫描', json: '{}', savedAt: 'ts' },
  comparison: [{
    id: 's1', name: '方案 A', kind: 'run', configText: 'sim: dice\n',
    metrics: { probability: 0.5 },
    chart: { id: 'pmf', title: '分布', kind: 'bars', series: [{ name: '分布', points: [{ label: '0', value: 1 }] }] },
    flags: [{ level: 'amber', title: '阈值极端', detail: '98%' }],
    createdAt: 'ts',
  }],
}

describe('draftContent 统一草稿信封', () => {
  it('往返保留对话会话（续聊）', () => {
    const intent: DesignIntent = {
      entry: 'idea', theme: '丝路贸易', playersMin: 2, playersMax: 4, durationMin: 45,
      complexity: 3, coreExperience: '讨价还价', keywords: ['工人放置'], gameKey: 'silkRoad',
    }
    const flow = submitIntent(createFlow('2026-12-14T10:00:00.000Z'), intent, '好的', '2026-12-14T10:01:00.000Z')
    const raw = serializeDraftContent({ board: notes, conversation: { state: flow } })
    const parsed = parseDraftContent(raw)
    expect(parsed.conversation?.state.stage).toBe('intent')
    expect(parsed.conversation?.state.intent?.theme).toBe('丝路贸易')
    expect(parsed.conversation?.state.pendingConfirm).toBe(true)
    expect(parsed.board).toEqual(notes)
    const detail = draftDetailToFlow({ configText: raw })
    expect(detail?.messages.length).toBe(flow.messages.length)
  })

  it('无对话段的草稿还原为 null', () => {
    expect(draftDetailToFlow({ configText: serializeDraftContent({ board: notes }) })).toBeNull()
    expect(draftDetailToFlow({ configText: null })).toBeNull()
  })

  it('往返保留便签 + 工作台整页（含报告）', () => {
    const raw = serializeDraftContent({ board: notes, workbench })
    const parsed = parseDraftContent(raw)
    expect(parsed.board).toEqual(notes)
    expect(parsed.workbench?.simConfig).toBe(workbench.simConfig)
    expect(parsed.workbench?.run?.md).toBe('# 报告')
    expect(parsed.workbench?.sweep?.rows).toHaveLength(1)
    expect(parsed.workbench?.comparison?.[0].name).toBe('方案 A')
    expect(parsed.workbench?.comparison?.[0].chart?.series[0].points[0].value).toBe(1)
    expect(parsed.workbench?.comparison?.[0].flags[0].title).toBe('阈值极端')
  })

  it('旧便签草稿（dicego-sticky-board）可无损读出，workbench 为空', () => {
    const parsed = parseDraftContent(serializeBoard(notes))
    expect(parsed.board).toEqual(notes)
    expect(parsed.workbench).toBeUndefined()
  })

  it('更早的纯文本 config_text 兜底成一张便签，不丢内容', () => {
    const legacy = '# 旧模拟配置\nsim: economy'
    const parsed = parseDraftContent(legacy)
    expect(parsed.board).toHaveLength(1)
    expect(parsed.board[0].text).toBe(legacy)
    expect(parsed.workbench).toBeUndefined()
  })

  it('空值得到空信封', () => {
    expect(parseDraftContent(null)).toEqual({ board: [] })
    expect(parseDraftContent('')).toEqual({ board: [] })
  })

  it('draftDetailToWorkbench 还原草稿身份与报告，id 保留用于续存', () => {
    const raw = serializeDraftContent({ board: notes, workbench })
    const state = draftDetailToWorkbench({
      id: 42, name: '续玩', gameText: 'meta:\n  key: g\n', configText: raw,
    })
    expect(state.id).toBe(42)
    expect(state.name).toBe('续玩')
    expect(state.gameText).toContain('key: g')
    expect(state.simConfig).toBe(workbench.simConfig)
    expect(state.board).toEqual(notes)
    expect(state.run?.md).toBe('# 报告')
    expect(state.comparison?.[0].name).toBe('方案 A')
  })

  it('缺 workbench 的旧草稿载入工作台时给缺省来源标签', () => {
    const state = draftDetailToWorkbench({
      id: 1, name: '便签草稿', gameText: null, configText: serializeBoard(notes),
    })
    expect(state.sourceLabel).toBe('云端草稿')
    expect(state.simConfig).toBe('')
    expect(state.run).toBeNull()
  })
})
