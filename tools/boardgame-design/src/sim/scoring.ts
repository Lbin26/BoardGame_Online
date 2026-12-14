/** 计分子系统：多来源 VP 的赛后分布、座位胜率与计分结构分析（种子可复现） */
import { mulberry32 } from '../rng.js'

export interface ScoringSource {
  key: string
  name?: string
  /** 该计分来源一旦达成贡献的 VP */
  value: number
  /** 单名玩家达成该来源的概率（声明式参数，不是策略 AI） */
  probability: number
}

export interface ScoringParams {
  sources: ScoringSource[]
  /** 玩家数（座位 0..players-1） */
  players: number
}

function percentile(sorted: number[], p: number): number {
  if (sorted.length === 0) return 0
  const idx = (sorted.length - 1) * p
  const lo = Math.floor(idx)
  const hi = Math.ceil(idx)
  return sorted[lo] + (sorted[hi] - sorted[lo]) * (idx - lo)
}

/**
 * 计分蒙特卡洛：每名玩家每局独立判定每个计分来源是否达成，汇总为
 * 终局分分布（含直方图/分位数）、座位胜率、平局率与来源贡献占比。
 */
export function simulateScoring(p: ScoringParams, seed: number, runs: number): {
  mean: number
  sd: number
  min: number
  max: number
  p10: number
  p50: number
  p90: number
  scoreSpread: number
  winRates: number[]
  drawRate: number
  sourceShare: { key: string; name?: string; share: number }[]
  histogram: { bucket: string; count: number }[]
} {
  if (p.players < 2) throw new Error('计分模拟至少需要 2 名玩家')
  if (p.sources.length === 0) throw new Error('计分模拟至少需要 1 个计分来源')
  const rng = mulberry32(seed)
  const wins = new Array<number>(p.players).fill(0)
  const contribution = new Map<string, number>(p.sources.map(s => [s.key, 0]))
  const scores: number[] = []
  let draws = 0
  let total = 0
  let totalSquares = 0
  let spreadSum = 0

  for (let r = 0; r < runs; r++) {
    const roundScores: number[] = []
    for (let seat = 0; seat < p.players; seat++) {
      let score = 0
      for (const s of p.sources) {
        if (rng() < s.probability) {
          score += s.value
          contribution.set(s.key, (contribution.get(s.key) ?? 0) + s.value)
        }
      }
      roundScores.push(score)
      scores.push(score)
      total += score
      totalSquares += score * score
    }
    const roundMax = Math.max(...roundScores)
    const roundMin = Math.min(...roundScores)
    const maxWinners = roundScores.filter(s => s === roundMax).length
    for (let seat = 0; seat < p.players; seat++) {
      if (roundScores[seat] === roundMax) wins[seat]++
    }
    spreadSum += roundMax - roundMin
    if (maxWinners > 1) draws++
  }

  scores.sort((a, b) => a - b)
  const mean = total / scores.length
  const variance = Math.max(0, totalSquares / scores.length - mean * mean)
  const min = scores[0]
  const max = scores[scores.length - 1]
  const bucketCount = 12
  const width = Math.max(1, Math.ceil((max - min + 1) / bucketCount))
  const counts = new Array<number>(Math.min(bucketCount, max - min + 1)).fill(0)
  for (const score of scores) {
    const idx = Math.min(counts.length - 1, Math.floor((score - min) / width))
    counts[idx]++
  }
  const histogram = counts.map((count, i) => {
    const from = min + i * width
    const to = Math.min(max, from + width - 1)
    return { bucket: from === to ? String(from) : `${from}-${to}`, count }
  })
  const totalContribution = [...contribution.values()].reduce((s, v) => s + v, 0)
  const sourceShare = p.sources.map(s => ({
    key: s.key,
    ...(s.name !== undefined ? { name: s.name } : {}),
    share: totalContribution === 0 ? 0 : (contribution.get(s.key) ?? 0) / totalContribution,
  }))

  return {
    mean,
    sd: Math.sqrt(variance),
    min,
    max,
    p10: percentile(scores, 0.1),
    p50: percentile(scores, 0.5),
    p90: percentile(scores, 0.9),
    scoreSpread: spreadSum / runs,
    winRates: wins.map(w => w / runs),
    drawRate: draws / runs,
    sourceShare,
    histogram,
  }
}
