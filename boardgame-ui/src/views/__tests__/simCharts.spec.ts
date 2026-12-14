import { describe, expect, it } from 'vitest'
import {
  flatMetrics, mergeCharts, resultMetric, runCharts, sweepChart,
} from '@/views/design/simCharts'

describe('simCharts 图表模型', () => {
  it('dice pmf → 分布柱状图，标签为命中数', () => {
    const charts = runCharts({ exact: { pmf: [0.25, 0.5, 0.25], probability: 0.5 } })
    expect(charts).toHaveLength(1)
    expect(charts[0].kind).toBe('bars')
    expect(charts[0].series[0].points.map(p => p.label)).toEqual(['0', '1', '2'])
  })

  it('economy rows → 得分与资源折线', () => {
    const charts = runCharts({
      rows: [
        { turn: 1, vp: 1, stocks: { gold: 2 } },
        { turn: 2, vp: 3, stocks: { gold: 4 } },
      ],
    })
    expect(charts[0].kind).toBe('line')
    expect(charts[0].series.map(s => s.name)).toEqual(['每回合 VP', 'gold'])
    expect(charts[0].series[1].points[1].value).toBe(4)
  })

  it('scoring / hand 结果各产出对应分布与胜率图', () => {
    const scoring = runCharts({
      histogram: [{ bucket: '0-1', count: 4 }],
      winRates: [0.6, 0.4],
    })
    expect(scoring.map(c => c.id)).toEqual(['score-hist', 'seat-rates'])
    expect(scoring[1].series[0].points[0].label).toBe('1号位')
    const hand = runCharts({
      targetRates: [{ key: 'pair', rate: 0.3 }],
      completedDistribution: [{ completed: 0, probability: 0.7 }],
    })
    expect(hand.map(c => c.id)).toEqual(['hand-rates', 'hand-completed'])
  })

  it('sweepChart 取同一指标成曲线，resultMetric 口径与后端一致', () => {
    const rows = [
      { value: 2, result: { exact: { probability: 0.2 } } },
      { value: 3, result: { exact: { probability: 0.7 } } },
    ]
    expect(resultMetric(rows[0].result)).toEqual({ key: 'exact.probability', value: 0.2 })
    const chart = sweepChart(rows)
    expect(chart?.kind).toBe('line')
    expect(chart?.series[0].points).toEqual([
      { label: '2', value: 0.2 }, { label: '3', value: 0.7 },
    ])
  })

  it('flatMetrics 扁平化两层标量；mergeCharts 按 x 标签对齐多方案', () => {
    expect(flatMetrics({ exact: { probability: 0.5 }, note: 'x', nested: { deep: { ignored: 1 } } }))
      .toEqual([{ key: 'exact.probability', value: 0.5 }, { key: 'note', value: 'x' }])
    const a = sweepChart([{ value: 2, result: { probability: 0.2 } }, { value: 3, result: { probability: 0.4 } }])!
    const b = sweepChart([{ value: 2, result: { probability: 0.3 } }, { value: 4, result: { probability: 0.6 } }])!
    const merged = mergeCharts([{ name: 'A', chart: a }, { name: 'B', chart: b }])
    expect(merged?.series.map(s => s.name)).toEqual(['A', 'B'])
    expect(merged?.series[1].points.map(p => p.label)).toEqual(['2', '4'])
    expect(merged?.series[1].points[0].value).toBe(0.3)
  })
})
