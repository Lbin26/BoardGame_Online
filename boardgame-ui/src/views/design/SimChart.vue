<script setup lang="ts">
/** 纯 SVG 图表：柱状分布与折线曲线，零图表库依赖，颜色全部走主题 token */
import { computed } from 'vue'
import type { ChartModel } from './simCharts'

const props = defineProps<{ model: ChartModel }>()

const W = 620
const H = 220
const LEFT = 48
const RIGHT = 14
const TOP = 26
const BOTTOM = 36

const points = computed(() => props.model.series.flatMap(s => s.points))
const labels = computed(() => {
  const seen: string[] = []
  for (const p of points.value) if (!seen.includes(p.label)) seen.push(p.label)
  return seen
})
const niceMax = computed(() => {
  const raw = Math.max(1e-9, ...points.value.map(p => p.value))
  const exp = Math.floor(Math.log10(raw))
  const base = Math.pow(10, exp)
  const n = raw / base
  return (n <= 1 ? 1 : n <= 2 ? 2 : n <= 5 ? 5 : 10) * base
})
const ticks = computed(() => [1, 0.5, 0].map(f => ({ y: yOf(niceMax.value * f), label: fmt(niceMax.value * f) })))

function fmt(v: number): string {
  if (v >= 100) return String(Math.round(v))
  return String(Number(v.toFixed(v >= 10 ? 1 : 3)))
}
function yOf(v: number): number {
  return TOP + (1 - v / niceMax.value) * (H - TOP - BOTTOM)
}
function xOf(label: string): number {
  const i = Math.max(0, labels.value.indexOf(label))
  return LEFT + (labels.value.length <= 1 ? 0.5 : i / (labels.value.length - 1)) * (W - LEFT - RIGHT)
}

const band = computed(() => (W - LEFT - RIGHT) / Math.max(1, labels.value.length))
const barWidth = computed(() => Math.min(42, Math.max(4, band.value * 0.68)))
const bars = computed(() => (props.model.series[0]?.points ?? []).map((p, i) => {
  const h = Math.max(0, yOf(0) - yOf(p.value))
  return {
    label: p.label,
    value: p.value,
    x: LEFT + i * band.value + (band.value - barWidth.value) / 2,
    y: yOf(p.value),
    height: h,
  }
}))
const lines = computed(() => props.model.series.map((s, i) => ({
  name: s.name,
  css: `series-${i % 3}`,
  d: s.points.map((p, j) => `${j === 0 ? 'M' : 'L'}${xOf(p.label).toFixed(1)},${yOf(p.value).toFixed(1)}`).join(' '),
  dots: s.points.map(p => ({ x: xOf(p.label), y: yOf(p.value), label: p.label, value: p.value })),
})))
const shownLabels = computed(() => {
  const step = Math.max(1, Math.ceil(labels.value.length / 9))
  return labels.value.map((label, i) => ({ label, x: xOf(label), show: i % step === 0 || i === labels.value.length - 1 }))
})
</script>

<template>
  <div class="chart-card">
    <div class="chart-title">{{ model.title }}</div>
    <svg class="chart-svg" :viewBox="`0 0 ${W} ${H}`" role="img" :aria-label="model.title">
      <g class="chart-grid">
        <line v-for="t in ticks" :key="t.label" :x1="LEFT" :x2="W - RIGHT" :y1="t.y" :y2="t.y" />
        <text v-for="t in ticks" :key="`l-${t.label}`" :x="LEFT - 6" :y="t.y + 4" text-anchor="end">{{ t.label }}</text>
      </g>
      <g v-if="model.kind === 'bars'">
        <rect
          v-for="b in bars" :key="b.label" class="bar series-0"
          :x="b.x" :y="b.y" :width="barWidth" :height="b.height" rx="3"
        >
          <title>{{ b.label }}: {{ fmt(b.value) }}</title>
        </rect>
      </g>
      <g v-else>
        <polyline v-for="l in lines" :key="l.name" class="line" :class="l.css" :points="l.d" fill="none" />
        <template v-for="l in lines" :key="`dots-${l.name}`">
          <circle v-for="(d, di) in l.dots" :key="`${l.name}-${di}`" class="dot" :class="l.css"
            :cx="d.x" :cy="d.y" r="3.5">
            <title>{{ d.label }}: {{ fmt(d.value) }}</title>
          </circle>
        </template>
      </g>
      <g class="chart-x">
        <text v-for="x in shownLabels" v-show="x.show" :key="x.label" :x="x.x" :y="H - 10" text-anchor="middle">{{ x.label }}</text>
      </g>
    </svg>
    <div v-if="model.series.length > 1" class="chart-legend">
      <span v-for="(s, i) in model.series" :key="s.name" class="legend-item">
        <i class="swatch" :class="`series-${i % 3}`" />{{ s.name }}
      </span>
    </div>
  </div>
</template>

<style scoped>
.chart-card {
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-1);
  padding: 12px 14px;
  margin: 12px 0;
}
.chart-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
  margin-bottom: 8px;
}
.chart-svg {
  display: block;
  width: 100%;
  height: auto;
}
.chart-grid line {
  stroke: var(--line);
  stroke-width: 1;
}
.chart-grid text,
.chart-x text {
  fill: var(--muted);
  font-size: 11px;
}
.bar.series-0 { fill: var(--color-primary); opacity: 0.85; }
.bar.series-0:hover { opacity: 1; }
.line { stroke-width: 2.5; stroke-linejoin: round; stroke-linecap: round; fill: none; }
.line.series-0 { stroke: var(--color-primary); }
.line.series-1 { stroke: var(--ok); }
.line.series-2 { stroke: var(--advance); }
.dot { stroke-width: 1.5; }
.dot.series-0 { stroke: var(--color-primary); fill: var(--color-primary); }
.dot.series-1 { stroke: var(--ok); fill: var(--ok); }
.dot.series-2 { stroke: var(--advance); fill: var(--advance); }
.swatch.series-0 { background: var(--color-primary); }
.swatch.series-1 { background: var(--ok); }
.swatch.series-2 { background: var(--advance); }
.chart-legend {
  display: flex;
  gap: 14px;
  flex-wrap: wrap;
  margin-top: 6px;
  font-size: 12px;
  color: var(--muted);
}
.legend-item { display: inline-flex; align-items: center; gap: 5px; }
.swatch { width: 12px; height: 3px; border-radius: 2px; display: inline-block; }
</style>
