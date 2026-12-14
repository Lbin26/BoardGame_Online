import { describe, it, expect } from 'vitest'
import { simulateScoring } from '../src/sim/scoring'

const params = {
  sources: [
    { key: 'always', name: '基础分', value: 1, probability: 1 },
    { key: 'half', value: 2, probability: 0.5 },
  ],
  players: 3,
}

describe('scoring 计分子系统', () => {
  it('同种子逐位可复现，换种子结果不同', () => {
    const a = simulateScoring(params, 42, 500)
    const b = simulateScoring(params, 42, 500)
    const c = simulateScoring(params, 43, 500)
    expect(a).toEqual(b)
    expect(a).not.toEqual(c)
  })

  it('直方图覆盖全部玩家局数，分位数有序', () => {
    const r = simulateScoring(params, 42, 400)
    expect(r.histogram.reduce((s, b) => s + b.count, 0)).toBe(params.players * 400)
    expect(r.p10).toBeLessThanOrEqual(r.p50)
    expect(r.p50).toBeLessThanOrEqual(r.p90)
    expect(r.min).toBeGreaterThanOrEqual(1)
    expect(r.max).toBeLessThanOrEqual(3)
    expect(r.scoreSpread).toBeGreaterThanOrEqual(0)
  })

  it('来源贡献占比之和为 1；对称配置下座位胜率接近', () => {
    const r = simulateScoring(params, 42, 3000)
    expect(r.sourceShare.reduce((s, x) => s + x.share, 0)).toBeCloseTo(1, 6)
    const fair = simulateScoring({
      sources: [{ key: 'same', value: 1, probability: 0.5 }], players: 4,
    }, 42, 3000)
    expect(Math.max(...fair.winRates) - Math.min(...fair.winRates)).toBeLessThan(0.15)
  })

  it('概率 0/1 的确定性来源 → 全胜者平局', () => {
    const r = simulateScoring({ sources: [{ key: 'fixed', value: 5, probability: 1 }], players: 2 }, 42, 100)
    expect(r.drawRate).toBe(1)
    expect(r.scoreSpread).toBe(0)
    expect(r.sourceShare[0].share).toBe(1)
  })
})
