<script setup lang="ts">
import { computed, ref } from 'vue'

import type { MechanismDetail } from '@/api/design'

const props = defineProps<{ mechanisms: MechanismDetail[] }>()

const query = ref('')
const expanded = ref<string | null>(null)

/** 多关键词空格分隔；命中 key / 名称 / 英文名 / 别名 / 体验词 / 分区中文名 */
function matchTerms(m: MechanismDetail, tokens: string[]): string[] {
  const pool = [
    m.key, m.name, m.nameEn, m.zone,
    ...(m.aliases ?? []),
    ...(m.experiences ?? []),
    ...(m.zones ?? []),
  ]
  return tokens.filter((t) => pool.some((v) => v.toLowerCase().includes(t) || t.includes(v.toLowerCase())))
}

const filtered = computed(() => {
  const tokens = query.value.trim().toLowerCase().split(/\s+/).filter(Boolean)
  if (tokens.length === 0) return props.mechanisms.map((m) => ({ m, hits: [] as string[] }))
  return props.mechanisms
    .map((m) => ({ m, hits: matchTerms(m, tokens) }))
    .filter((r) => r.hits.length === tokens.length)
    .sort((a, b) => b.hits.length - a.hits.length)
})

const ELEMENT_KEYS = ['说明', '代表作', '设计旋钮', '常见坑', '常见组合']

function toggle(key: string) {
  expanded.value = expanded.value === key ? null : key
}
</script>

<template>
  <div class="mechanisms-panel">
    <div class="mech-search-row">
      <el-input v-model="query" class="mech-search" placeholder="体验词 / 机制名 / key / 分区，如：背叛 竞速 手速" clearable />
      <span class="mech-hint">体验词来自玩家常用说法；空格分隔可叠加筛选</span>
    </div>
    <div class="mech-list">
      <div v-for="row in filtered" :key="row.m.key" class="mech-item op rise" @click="toggle(row.m.key)">
        <div class="mech-head">
          <span class="mech-name" :title="row.m.name">{{ row.m.name }}</span>
          <div class="mech-meta">
            <span class="mech-en" :title="row.m.nameEn">{{ row.m.nameEn }}</span>
            <span class="mech-zone">{{ row.m.zone }}</span>
          </div>
        </div>
        <div v-if="row.m.experiences?.length" class="mech-experiences">
          <span v-for="x in row.m.experiences" :key="x" class="exp-tag" :class="{ hit: row.hits.some((h) => x.toLowerCase().includes(h)) }">{{ x }}</span>
        </div>
        <div v-if="expanded === row.m.key" class="mech-detail">
          <p v-for="k in ELEMENT_KEYS" :key="k"><b>{{ k }}：</b>{{ row.m.elements[k] }}</p>
        </div>
      </div>
      <p v-if="filtered.length === 0" class="mech-empty">没有匹配的机制，换个体验词试试</p>
    </div>
  </div>
</template>

<style scoped>
.mech-search-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}
.mech-search {
  max-width: 420px;
}
.mech-hint {
  color: var(--muted);
  font-size: 12px;
}
.mech-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  align-items: start;
  gap: 12px;
}
.mech-item {
  border: 1px solid var(--line);
  border-radius: var(--radius);
  padding: 12px 16px;
  cursor: pointer;
  color: var(--ink);
  background: var(--surface-2);
}
.mech-head {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-height: 44px;
}
.mech-name {
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mech-meta {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex-wrap: wrap;
}
.mech-en,
.mech-zone {
  color: var(--muted);
  font-size: 12px;
}
.mech-en {
  max-width: 150px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mech-experiences {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 8px;
}
.exp-tag {
  border: 1px solid var(--line);
  border-radius: 999px;
  padding: 1px 8px;
  font-size: 11px;
  color: var(--muted);
}
.exp-tag.hit {
  border-color: var(--color-primary);
  color: var(--color-primary);
  background: var(--accent-soft);
}
.mech-detail {
  margin-top: 10px;
  border-top: 1px dashed var(--line);
  padding-top: 8px;
  font-size: 13px;
  line-height: 1.7;
}
.mech-detail b {
  color: var(--color-primary);
}
.mech-empty {
  color: var(--muted);
}
</style>
