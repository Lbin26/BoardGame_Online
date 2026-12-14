/**
 * 模拟结果 → 图表模型（纯函数，不依赖图表库）。
 * 与后端 flags.ts 的 resultMetric 取数口径一致：优先命中率/胜率/VP 等可比指标。
 */
export interface ChartPoint { label: string; value: number }
export interface ChartSeries { name: string; points: ChartPoint[] }
export interface ChartModel {
  id: string
  title: string
  kind: 'bars' | 'line'
  series: ChartSeries[]
}

type Obj = Record<string, unknown>
const isObj = (v: unknown): v is Obj => typeof v === 'object' && v !== null && !Array.isArray(v)
const num = (v: unknown): number | null => (typeof v === 'number' && Number.isFinite(v) ? v : null)

function at(obj: unknown, path: string): unknown {
  return path.split('.').reduce<unknown>((v, seg) => (isObj(v) ? v[seg] : undefined), obj)
}

/** 点数太多时等距抽样，保持 SVG 轻量且标签可读 */
function sample<T>(items: T[], max = 60): T[] {
  if (items.length <= max) return items
  const step = Math.ceil(items.length / max)
  const out = items.filter((_, i) => i % step === 0)
  const last = items[items.length - 1]
  if (out[out.length - 1] !== last) out.push(last)
  return out
}

function pointsFrom(values: number[], labels?: string[]): ChartPoint[] {
  return sample(values).map((v, i) => ({ label: labels?.[i] ?? String(i + 1), value: v }))
}

function bars(id: string, title: string, pairs: { label: string; value: number }[]): ChartModel | null {
  if (pairs.length === 0) return null
  return { id, title, kind: 'bars', series: [{ name: title, points: sample(pairs) }] }
}

function line(id: string, title: string, series: ChartSeries[]): ChartModel | null {
  if (series.length === 0 || series[0].points.length === 0) return null
  return { id, title, kind: 'line', series }
}

/** 单次模拟 → 可展示图表（无图表数据的 sim 返回空数组） */
export function runCharts(result: Obj): ChartModel[] {
  const charts: ChartModel[] = []
  if (Array.isArray(at(result, 'exact.pmf'))) {
    const pmf = at(result, 'exact.pmf') as unknown[]
    const c = bars('pmf', '命中骰数的精确分布', pmf.map((v, i) => ({ label: String(i), value: num(v) ?? 0 })))
    if (c) charts.push(c)
  }
  if (Array.isArray(result.rows)) {
    const rows = result.rows as unknown[]
    const vp = rows.map(r => num(at(r, 'vp'))).filter((v): v is number => v !== null)
    const series: ChartSeries[] = []
    if (vp.length === rows.length && vp.length > 1) {
      series.push({ name: '每回合 VP', points: pointsFrom(vp, vp.map((_, i) => `T${i + 1}`)) })
    }
    const first = isObj(rows[0]) ? rows[0].stocks : undefined
    if (isObj(first)) {
      for (const key of Object.keys(first).slice(0, 3)) {
        const values = rows.map(r => num(at(r, `stocks.${key}`))).filter((v): v is number => v !== null)
        if (values.length === rows.length && values.length > 1) {
          series.push({ name: key, points: pointsFrom(values, values.map((_, i) => `T${i + 1}`)) })
        }
      }
    }
    const c = line('economy-trend', '资源与得分随回合变化', series)
    if (c) charts.push(c)
  }
  if (Array.isArray(result.histogram)) {
    const c = bars('score-hist', '终局得分分布', (result.histogram as unknown[])
      .filter(isObj)
      .map(h => ({ label: String(h.bucket ?? ''), value: num(h.count) ?? 0 })))
    if (c) charts.push(c)
  }
  if (Array.isArray(result.winRates)) {
    const c = bars('seat-rates', '各座位胜率', (result.winRates as unknown[])
      .map((v, i) => ({ label: `${i + 1}号位`, value: (num(v) ?? 0) * 100 })))
    if (c) charts.push({ ...c, title: `${c.title}（%）` })
  }
  if (Array.isArray(result.targetRates)) {
    const c = bars('hand-rates', '手牌目标达成率', (result.targetRates as unknown[])
      .filter(isObj)
      .map(t => ({ label: String(t.key ?? ''), value: (num(t.rate) ?? 0) * 100 })))
    if (c) charts.push({ ...c, title: `${c.title}（%）` })
  }
  if (Array.isArray(result.completedDistribution)) {
    const c = bars('hand-completed', '完成目标数分布', (result.completedDistribution as unknown[])
      .filter(isObj)
      .map(d => ({ label: String(d.completed ?? ''), value: num(d.probability) ?? 0 })))
    if (c) charts.push(c)
  }
  const conflictRates = [
    { label: '攻方胜率', value: (num(result.attackerWinRate) ?? 0) * 100 },
    { label: '守方胜率', value: (num(result.defenderWinRate) ?? 0) * 100 },
    { label: '平局率', value: (num(result.drawRate) ?? 0) * 100 },
  ]
  if (num(result.attackerWinRate) !== null) {
    const c = bars('conflict-rates', '对抗结果分布（%）', conflictRates)
    if (c) charts.push(c)
  }
  return charts
}

/** 从一份结果里挑可比指标；与后端 resultMetric 同一优先级 */
export function resultMetric(result: Obj, prefer?: string): { key: string; value: number } | null {
  const paths = prefer
    ? [prefer, 'exact.probability', 'attackerWinRate', 'probability', 'totalVp', 'mean', 'meanCompleted', 'anyRate', 'expectedCount']
    : ['exact.probability', 'attackerWinRate', 'probability', 'totalVp', 'mean', 'meanCompleted', 'anyRate', 'expectedCount']
  for (const path of paths) {
    const v = num(at(result, path))
    if (v !== null) return { key: path, value: v }
  }
  // 兜底：顶层第一个有限数值（如测试/自定义 sim 的 vp）
  for (const [k, v] of Object.entries(result)) {
    const n = num(v)
    if (n !== null) return { key: k, value: n }
  }
  return null
}

/** 参数扫描 → 曲线；同一次扫描的每行取同一指标 */
export function sweepChart(
  rows: { value: number | string; result: Record<string, unknown> }[],
  prefer?: string,
): ChartModel | null {
  if (rows.length === 0) return null
  const metric = resultMetric(rows[0].result, prefer)
  if (!metric) return null
  const points = rows
    .map(r => ({ label: String(r.value), value: resultMetric(r.result, metric.key)?.value ?? 0 }))
  return line('sweep-curve', `指标随参数变化：${metric.key}`, [{ name: metric.key, points }])
}

/** 方案对比的指标表：扁平化两层标量，供并排展示 */
export function flatMetrics(result: Obj, prefix = '', depth = 2): { key: string; value: number | string }[] {
  const out: { key: string; value: number | string }[] = []
  for (const [k, v] of Object.entries(result)) {
    const key = prefix ? `${prefix}.${k}` : k
    if (typeof v === 'number' || typeof v === 'string') out.push({ key, value: v })
    else if (typeof v === 'boolean') out.push({ key, value: String(v) })
    else if (depth > 1 && isObj(v)) out.push(...flatMetrics(v, key, depth - 1))
  }
  return out
}

/** 多方案曲线叠加：按 x 标签对齐，缺失点不连线 */
export function mergeCharts(items: { name: string; chart: ChartModel | null }[]): ChartModel | null {
  const valid = items.filter((i): i is { name: string; chart: ChartModel } =>
    !!i.chart && i.chart.kind === 'line' && i.chart.series.length > 0)
  if (valid.length === 0) return null
  const labels: string[] = []
  for (const item of valid) {
    for (const p of item.chart.series[0].points) if (!labels.includes(p.label)) labels.push(p.label)
  }
  const series: ChartSeries[] = valid.map(item => {
    const map = new Map(item.chart.series[0].points.map(p => [p.label, p.value]))
    return {
      name: item.name,
      points: labels.filter(l => map.has(l)).map(l => ({ label: l, value: map.get(l)! })),
    }
  })
  return { id: 'compare-curves', title: '多方案指标对比', kind: 'line', series }
}
