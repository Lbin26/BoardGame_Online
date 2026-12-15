<script setup lang="ts">
import { computed, ref } from 'vue'

import type { MechanismDetail, SampleEntry } from '@/api/design'

const props = defineProps<{ samples: SampleEntry[]; mechanisms?: MechanismDetail[] }>()

const expanded = ref<string | null>(null)
const zoneFilter = ref('')
const mechFilter = ref('')

/** 分区中文名：覆盖 schema ZONE_KEYS 全部 7 个，未登记时回退 key */
const ZONE_LABELS: Record<string, string> = {
  party: '派对/聚会',
  family: '家庭/亲子',
  strategy: '策略/重策',
  card: '卡牌构筑',
  narrative: '叙事/身份',
  abstract: '抽象/双人',
  heavy: '重度/重策',
}
function zoneLabel(key: string): string {
  return ZONE_LABELS[key] ?? key
}

/** 机制 key → 中文名（来自机制库，缺失时回退 key） */
const mechNames = computed(() => {
  const map = new Map<string, string>()
  for (const m of props.mechanisms ?? []) map.set(m.key, m.name)
  return map
})

/** 筛选选项从样本数据派生，样本扩充后自动更新 */
const zoneOptions = computed(() => {
  const keys = new Set<string>()
  for (const s of props.samples) {
    const zone = (s.doc as SampleDocLike).meta?.zone
    if (zone) keys.add(zone)
  }
  return [...keys].sort().map((key) => ({ key, label: zoneLabel(key) }))
})

const mechOptions = computed(() => {
  const keys = new Set<string>()
  for (const s of props.samples) {
    for (const m of (s.doc as SampleDocLike).mechanisms ?? []) keys.add(m)
  }
  return [...keys].sort().map((key) => ({ key, label: mechNames.value.get(key) ?? key }))
})

const filtered = computed(() => {
  return props.samples.filter((s) => {
    const doc = s.doc as SampleDocLike
    if (zoneFilter.value && doc.meta?.zone !== zoneFilter.value) return false
    if (mechFilter.value && !(doc.mechanisms ?? []).includes(mechFilter.value)) return false
    return true
  })
})

function toggle(key: string) {
  expanded.value = expanded.value === key ? null : key
}

function clearFilters() {
  zoneFilter.value = ''
  mechFilter.value = ''
}

interface SampleDocLike {
  meta?: { name?: string; zone?: string }
  mechanisms?: string[]
  analysis?: {
    confidence?: string
    whyFun?: string
    remixable?: string[]
    pitfalls?: string
    sources?: { title: string }[]
  }
}

function docOf(s: SampleEntry): SampleDocLike {
  return s.doc as SampleDocLike
}
</script>

<template>
  <div class="samples-panel">
    <div class="sample-filters">
      <el-select v-model="zoneFilter" class="filter-select" placeholder="全部分区" clearable>
        <el-option v-for="z in zoneOptions" :key="z.key" :label="z.label" :value="z.key" />
      </el-select>
      <el-select v-model="mechFilter" class="filter-select" placeholder="全部机制" clearable filterable>
        <el-option v-for="m in mechOptions" :key="m.key" :label="m.label" :value="m.key" />
      </el-select>
      <span class="filter-count">{{ filtered.length }} / {{ samples.length }} 款</span>
      <el-button v-if="zoneFilter || mechFilter" link size="small" @click="clearFilters">清除筛选</el-button>
    </div>
    <div v-if="filtered.length === 0" class="sample-empty">没有符合条件的样本，换个分区或机制试试。</div>
    <div v-else class="sample-grid">
      <div v-for="s in filtered" :key="s.key" class="sample-card op rise" @click="toggle(s.key)">
        <div class="sample-head">
          <span class="sample-name" :title="docOf(s).meta?.name ?? s.key">{{ docOf(s).meta?.name ?? s.key }}</span>
          <div class="sample-meta">
            <span class="sample-zone">{{ zoneLabel(docOf(s).meta?.zone ?? '') }}</span>
            <span class="sample-confidence">置信度 {{ docOf(s).analysis?.confidence }}</span>
          </div>
        </div>
        <div
          class="sample-tags"
          :title="(docOf(s).mechanisms ?? []).map((m) => mechNames.get(m) ?? m).join('、')"
        >
          <span v-for="m in docOf(s).mechanisms ?? []" :key="m" class="tag" :class="{ active: mechFilter === m }" :title="mechNames.get(m) ?? m">{{ mechNames.get(m) ?? m }}</span>
        </div>
        <div v-if="expanded === s.key" class="sample-detail">
          <h4>为什么好玩</h4>
          <p>{{ docOf(s).analysis?.whyFun }}</p>
          <h4>可借鉴点</h4>
          <ul>
            <li v-for="(r, i) in docOf(s).analysis?.remixable ?? []" :key="i">{{ r }}</li>
          </ul>
          <h4>常见坑</h4>
          <p>{{ docOf(s).analysis?.pitfalls }}</p>
          <h4>来源</h4>
          <ul>
            <li v-for="(src, i) in docOf(s).analysis?.sources ?? []" :key="i">{{ src.title }}</li>
          </ul>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.sample-filters {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}
.filter-select {
  width: 200px;
  max-width: 100%;
}
.filter-count {
  color: var(--muted);
  font-size: 12px;
}
.sample-empty {
  padding: 28px 12px;
  text-align: center;
  color: var(--muted);
  font-size: 13px;
  border: 1px dashed var(--line);
  border-radius: var(--radius);
}
.sample-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  align-items: start;
  gap: 14px;
}
.sample-card {
  border: 1px solid var(--line);
  border-radius: var(--radius);
  padding: 14px 16px;
  cursor: pointer;
  color: var(--ink);
  background: var(--surface-2);
}
.sample-head {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-height: 44px;
}
.sample-name {
  font-family: var(--font-display);
  font-size: 17px;
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sample-meta {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex-wrap: wrap;
}
.sample-zone,
.sample-confidence {
  color: var(--muted);
  font-size: 12px;
}
.sample-tags {
  margin-top: 8px;
  display: flex;
  flex-wrap: nowrap;
  gap: 6px;
  overflow: hidden;
  /* 固定单行高度，避免标签多的卡片（如伯明翰）比同行高出一行 */
  min-height: 20px;
  max-height: 20px;
}
.sample-tags .tag {
  flex: 0 0 auto;
}
.tag {
  border: 1px solid var(--line);
  border-radius: 999px;
  padding: 1px 9px;
  font-size: 12px;
  color: var(--muted);
  max-width: 150px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tag.active {
  border-color: var(--color-primary);
  color: var(--color-primary);
  background: var(--accent-soft);
}
.sample-detail {
  margin-top: 12px;
  border-top: 1px dashed var(--line);
  padding-top: 10px;
  font-size: 13px;
  line-height: 1.7;
}
.sample-detail h4 {
  margin: 10px 0 4px;
  color: var(--color-primary);
  font-size: 13px;
}
.sample-detail ul {
  margin: 0;
  padding-left: 18px;
}
</style>
