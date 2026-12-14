import { describe, it, expect } from 'vitest'
import { simulateHand } from '../src/sim/hand'

const params = {
  deck: [{ key: 'a', count: 4 }, { key: 'b', count: 4 }, { key: 'x', count: 8 }],
  handSize: 5,
  targets: [
    { key: 'pairA', name: '双 A', cards: [{ key: 'a', count: 2 }] },
    { key: 'tripleB', cards: [{ key: 'b', count: 3 }] },
  ],
}

describe('hand 手牌子系统', () => {
  it('同种子逐位可复现', () => {
    expect(simulateHand(params, 42, 400)).toEqual(simulateHand(params, 42, 400))
  })

  it('分布概率和为 1，单目标时 anyRate 与达成率一致', () => {
    const r = simulateHand(params, 42, 800)
    expect(r.completedDistribution.reduce((s, d) => s + d.probability, 0)).toBeCloseTo(1, 9)
    expect(r.completedDistribution.length).toBe(3)
    expect(r.meanCompleted).toBeGreaterThan(0)
    const single = simulateHand({ ...params, targets: [params.targets[0]] }, 42, 400)
    expect(single.anyRate).toBe(single.targetRates[0].rate)
    expect(single.allRate).toBe(single.targetRates[0].rate)
    expect(single.effectiveHandSize).toBe(5)
  })

  it('目标牌占比越高达成率越高', () => {
    const rich = simulateHand({ ...params, handSize: 10, targets: [params.targets[0]] }, 42, 500)
    const poor = simulateHand({ ...params, handSize: 2, targets: [params.targets[0]] }, 42, 500)
    expect(rich.targetRates[0].rate).toBeGreaterThan(poor.targetRates[0].rate)
  })

  it('超出牌库或目标引用不存在的牌 → throw', () => {
    expect(() => simulateHand({ ...params, handSize: 17 }, 42, 10)).toThrow('超出牌库总数')
    expect(() => simulateHand({
      ...params,
      targets: [{ key: 'bad', cards: [{ key: 'missing', count: 1 }] }],
    }, 42, 10)).toThrow('不存在')
  })
})
