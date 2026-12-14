import { describe, it, expect } from 'vitest'
import { detectBalanceFlags, detectSweepFlags, resultMetric } from '../src/sim/flags'
import { renderReport } from '../src/report'

describe('平衡红旗自动检测', () => {
  it('economy：noSink / stalled 报红，净流入失衡报黄', () => {
    const flags = detectBalanceFlags('economy', {
      rows: [], noSink: ['gold'], stalled: true, stallFromTurn: 4,
      netFlow: { gold: 12, wood: 1 },
    })
    expect(flags.map(f => f.title)).toContain('资源卡死风险')
    expect(flags.map(f => f.title)).toContain('策略中途停摆')
    expect(flags.map(f => f.title)).toContain('资源净流入失衡')
    expect(flags[0].level).toBe('red')
    expect(flags[0].rubric).toContain('资源卡死')
  })

  it('conflict 阵营失衡 / scoring 座位优势 / hand 目标不可达 → 红', () => {
    expect(detectBalanceFlags('conflict', { attackerWinRate: 0.8, defenderWinRate: 0.15, drawRate: 0.05, meanRounds: 3 })[0].title)
      .toBe('阵营胜率失衡')
    const scoring = detectBalanceFlags('scoring', { winRates: [0.6, 0.2], sourceShare: [{ key: 'a', share: 0.8 }] })
    expect(scoring.map(f => f.title)).toEqual(['座位优势', '计分单点依赖'])
    expect(detectBalanceFlags('hand', { targetRates: [{ key: 'a', rate: 0.01 }, { key: 'b', rate: 0.6 }], anyRate: 0.6 })[0].title)
      .toBe('手牌目标几乎不可达')
  })

  it('dice 极端阈值与 MC 偏离 → 黄；非有限值 → 红', () => {
    const flags = detectBalanceFlags('dice', {
      exact: { probability: 0.99, mean: 1, pmf: [] }, mc: { probability: 0.9, mean: 1 },
    })
    expect(flags.map(f => f.title)).toEqual(['判定阈值过于极端', '蒙特卡洛与精确值偏离'])
    expect(detectBalanceFlags('cards', { expectedDrawsToFirst: Infinity })[0].level).toBe('red')
  })

  it('sweep 跨阈值敏感 + 多次出现单项红旗', () => {
    const rows = [0.05, 0.9].map(value => ({ value, result: { exact: { probability: value }, noSink: [] } }))
    expect(resultMetric(rows[0].result)).toBe(0.05)
    const flags = detectSweepFlags('dice', rows)
    expect(flags.some(f => f.title === '参数跨越关键阈值')).toBe(true)
    const repeated = detectSweepFlags('economy', [
      { value: 2, result: { noSink: ['gold'] } },
      { value: 4, result: { noSink: ['gold'] } },
    ])
    expect(repeated[0].detail).toContain('2/2')
  })

  it('renderReport 把红旗写进 md 与 json', () => {
    const config = { game: 'x.yaml', sim: 'economy' as const, from: 'subsystems.economy' }
    const { md, json } = renderReport({
      title: 't', config, params: {}, result: { noSink: ['gold'] },
    })
    expect(md).toContain('## 平衡红旗')
    expect(md).toContain('资源卡死风险')
    expect(JSON.parse(json).flags[0].title).toBe('资源卡死风险')
  })
})
