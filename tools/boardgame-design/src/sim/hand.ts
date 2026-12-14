/** 手牌子系统：从牌库发一手牌，统计目标组合的达成概率与组合数分布（种子可复现） */
import { mulberry32 } from '../rng.js'

export interface HandParams {
  deck: { key: string; count: number }[]
  handSize: number
  targets: { key: string; name?: string; cards: { key: string; count: number }[] }[]
}

/**
 * 手牌蒙特卡洛：无放回抽 handSize 张，逐目标检查所需牌型是否齐备。
 * 部分 Fisher–Yates 洗牌，避免整牌库复制排序；单 RNG 流贯穿全部 runs。
 */
export function simulateHand(p: HandParams, seed: number, runs: number): {
  targetRates: { key: string; name?: string; rate: number }[]
  completedDistribution: { completed: number; probability: number }[]
  meanCompleted: number
  anyRate: number
  allRate: number
  effectiveHandSize: number
} {
  const pool: string[] = []
  for (const entry of p.deck) {
    for (let i = 0; i < entry.count; i++) pool.push(entry.key)
  }
  if (p.handSize > pool.length) {
    throw new Error(`handSize 超出牌库总数: ${p.handSize} > ${pool.length}`)
  }
  const deckKeys = new Set(pool)
  for (const target of p.targets) {
    for (const card of target.cards) {
      if (!deckKeys.has(card.key)) throw new Error(`目标 ${target.key} 引用了牌库中不存在的牌: ${card.key}`)
    }
  }

  const rng = mulberry32(seed)
  const hits = new Array<number>(p.targets.length).fill(0)
  const completed = new Array<number>(p.targets.length + 1).fill(0)
  const counts = new Map<string, number>()
  let any = 0
  let all = 0
  let completedSum = 0
  const size = p.handSize

  for (let r = 0; r < runs; r++) {
    // 只洗出前 size 张：后续牌不会被抽到，无需参与置换
    for (let i = 0; i < size; i++) {
      const j = i + Math.floor(rng() * (pool.length - i))
      const tmp = pool[i]
      pool[i] = pool[j]
      pool[j] = tmp
    }
    counts.clear()
    for (let i = 0; i < size; i++) counts.set(pool[i], (counts.get(pool[i]) ?? 0) + 1)
    let n = 0
    for (let t = 0; t < p.targets.length; t++) {
      const ok = p.targets[t].cards.every(c => (counts.get(c.key) ?? 0) >= c.count)
      if (ok) {
        hits[t]++
        n++
      }
    }
    completed[n]++
    completedSum += n
    if (n > 0) any++
    if (n === p.targets.length) all++
  }

  return {
    targetRates: p.targets.map((t, i) => ({ key: t.key, ...(t.name !== undefined ? { name: t.name } : {}), rate: hits[i] / runs })),
    completedDistribution: completed.map((c, i) => ({ completed: i, probability: c / runs })),
    meanCompleted: completedSum / runs,
    anyRate: any / runs,
    allRate: all / runs,
    effectiveHandSize: size,
  }
}
