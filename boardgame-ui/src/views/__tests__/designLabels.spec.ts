import { describe, expect, it } from 'vitest'
import {
  gameOverview,
  humanizeMetrics,
  humanizeSourceLabel,
  humanizeWarning,
  mechanismLabel,
  metricLabel,
  rubricLabel,
  simLabel,
} from '../design/designLabels'
import type { MechanismDetail } from '@/api/design'

const mechs: MechanismDetail[] = [
  {
    key: 'bluffing', name: '吹牛', nameEn: 'Bluffing', zone: 'party',
    zones: ['party'], aliases: [], experiences: ['骗人'], elements: {},
  },
  {
    key: 'set-collection', name: '成套收集', nameEn: 'Set Collection', zone: 'family',
    zones: ['family'], aliases: [], experiences: [], elements: {},
  },
]

describe('designLabels 人话映射', () => {
  it('模拟类型翻译成人话，未登记回退原文', () => {
    expect(simLabel('economy')).toBe('经济循环')
    expect(simLabel('conflict')).toBe('对抗战斗')
    expect(simLabel('unknownSim')).toBe('unknownSim')
  })

  it('指标 key 翻译成人话，未登记回退原文', () => {
    expect(metricLabel('totalVp')).toBe('总胜利点')
    expect(metricLabel('attackerWinRate')).toBe('进攻方胜率')
    expect(metricLabel('customMetric')).toBe('customMetric')
  })

  it('humanizeMetrics 只翻译 key，保留值', () => {
    expect(humanizeMetrics([['probability', 0.5], ['foo', 7]])).toEqual([
      ['命中概率', 0.5],
      ['foo', 7],
    ])
  })

  it('rubric 去掉编号，空值安全', () => {
    expect(rubricLabel('3. 先手优势')).toBe('先手优势')
    expect(rubricLabel(undefined)).toBe('')
  })

  it('机制 key 用机制库中文名，库里没有回退 key', () => {
    expect(mechanismLabel('bluffing', mechs)).toBe('吹牛')
    expect(mechanismLabel('mystery', mechs)).toBe('mystery')
  })

  it('gameOverview 抽取名称/人数/时长/机制中文名，缺字段留空', () => {
    const yaml = [
      'schemaVersion: 1',
      'meta:',
      '  name: 测试游戏',
      '  players:',
      '    min: 2',
      '    max: 4',
      '  durationMin: 30',
      'mechanisms:',
      '  - bluffing',
      'turnStructure:',
      '  phases:',
      '    - key: p1',
      '      name: 出牌',
      '    - key: p2',
      '      name: 计分',
    ].join('\n')
    const o = gameOverview(yaml, mechs)
    expect(o.name).toBe('测试游戏')
    expect(o.players).toBe('2–4 人')
    expect(o.duration).toBe('约 30 分钟')
    expect(o.mechanisms).toEqual(['吹牛'])
    expect(o.phases).toEqual(['出牌', '计分'])
  })

  it('gameOverview 对空文本不抛错', () => {
    const o = gameOverview('', mechs)
    expect(o).toEqual({ name: '', players: '', duration: '', mechanisms: [], phases: [] })
  })

  it('humanizeWarning 把三条服务端警告翻成人话，不留机制 key / 模板 key / camelCase', () => {
    const noHit = humanizeWarning('关键词无命中，已回退到 set-collection；请换说法或先补体验词标签', mechs)
    expect(noHit).toContain('成套收集')
    expect(noHit).not.toContain('set-collection')

    const numeric = humanizeWarning('数值模板「有限信息/推理」(hidden-info/推理)，仅为起点，非平衡结论', mechs)
    expect(numeric).toContain('有限信息/推理')
    expect(numeric).not.toContain('hidden-info')

    const keyWarn = humanizeWarning('key「MyGame」非 camelCase，已回退为 remixGame', mechs)
    expect(keyWarn).not.toContain('camelCase')
    expect(keyWarn).not.toContain('remixGame')
  })

  it('humanizeWarning 缺机制库时回退通用人话，匹配不上原样返回不吞信息', () => {
    const noHit = humanizeWarning('关键词无命中，已回退到 set-collection；请换说法或先补体验词标签', [])
    expect(noHit).toContain('默认收集玩法')

    const unknown = '服务端新增的一条警告'
    expect(humanizeWarning(unknown, mechs)).toBe(unknown)
  })

  it('humanizeSourceLabel 去掉尾部英文模板 key，普通来源原样保留', () => {
    expect(humanizeSourceLabel('关键词重组：有限信息/推理 · hidden-info')).toBe('关键词重组：有限信息/推理')
    expect(humanizeSourceLabel('预置：王权骰铸')).toBe('预置：王权骰铸')
    expect(humanizeSourceLabel('对话设计：我的游戏')).toBe('对话设计：我的游戏')
  })
})
