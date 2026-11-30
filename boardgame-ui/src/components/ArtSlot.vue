<script setup lang="ts">
/** 通用美术素材槽：有图显图，无图显示可替换的占位框 */
import { computed } from 'vue'
import { slotUrl, type ArtSlot } from '@/constants/rootBoard'

const props = defineProps<{
  slot: ArtSlot
  /** 占位框紧凑模式（版图上的小点位） */
  compact?: boolean
}>()

const url = computed(() => slotUrl(props.slot))
</script>

<template>
  <div class="art-slot" :class="{ compact, filled: !!url, empty: !url }">
    <template v-if="url">
      <img :src="url" :alt="slot.label" />
    </template>
    <template v-else>
      <span class="slot-icon" aria-hidden="true">＋</span>
      <span v-if="!compact" class="slot-label">{{ slot.label }}</span>
      <span v-if="!compact" class="slot-file">{{ slot.file }}</span>
    </template>
  </div>
</template>

<style scoped lang="scss">
.art-slot {
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;

  &.filled img {
    width: 100%;
    height: 100%;
    object-fit: contain;
    display: block;
  }

  &.empty {
    border: 1px dashed var(--color-primary);
    border-radius: 8px;
    background: var(--accent-soft);
    flex-direction: column;
    gap: 4px;
    padding: 6px;
    text-align: center;
    color: var(--color-primary);
  }

  &.compact.empty {
    border-radius: 50%;
    padding: 0;
  }
}

.slot-icon {
  font-size: 18px;
  line-height: 1;
  opacity: 0.85;
}
.compact .slot-icon {
  font-size: 14px;
}
.slot-label {
  font-size: 12px;
  font-weight: 600;
}
.slot-file {
  font-size: 10px;
  opacity: 0.7;
  word-break: break-all;
}
</style>
