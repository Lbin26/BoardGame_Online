<script setup lang="ts">
/**
 * 便签墙：在画板区域内自由摆放彩色便签，拖动头部移动、切换形状/颜色、编辑文字。
 * 纯前端交互，数据通过 v-model 交给父组件序列化到草稿的 config_text。
 */
import { ref } from 'vue'

import {
  createNote,
  STICKY_COLORS,
  STICKY_SHAPES,
  type StickyColor,
  type StickyNote,
  type StickyShape,
} from './stickyBoard'

const props = defineProps<{ modelValue: StickyNote[] }>()
const emit = defineEmits<{ 'update:modelValue': [notes: StickyNote[]] }>()

const boardRef = ref<HTMLElement | null>(null)
/** 新建便签默认形状 */
const defaultShape = ref<StickyShape>('sticky')
/** clamp 用的最大便签尺寸（圆形 150，其余 168×130） */
const MAX_W = 168
const MAX_H = 150

/** 拖拽中的便签：记录指针起点与便签原始坐标 */
const dragging = ref<{ id: string; pointerX: number; pointerY: number; originX: number; originY: number } | null>(null)

const SHAPE_ICON: Record<StickyShape, string> = {
  sticky: '▭',
  square: '■',
  circle: '●',
  round: '⬤',
}

function commit(notes: StickyNote[]): void {
  emit('update:modelValue', notes)
}

function patchNote(id: string, changes: Partial<StickyNote>): void {
  commit(props.modelValue.map((n) => (n.id === id ? { ...n, ...changes } : n)))
}

function addNote(): void {
  commit([...props.modelValue, createNote(props.modelValue.length, defaultShape.value)])
}

function removeNote(id: string): void {
  commit(props.modelValue.filter((n) => n.id !== id))
}

function clearNotes(): void {
  commit([])
}

/** 循环切换到下一种形状 */
function cycleShape(note: StickyNote): void {
  const i = STICKY_SHAPES.findIndex((s) => s.key === note.shape)
  const next = STICKY_SHAPES[(i + 1) % STICKY_SHAPES.length].key
  patchNote(note.id, { shape: next })
}

function noteStyle(note: StickyNote): Record<string, string> {
  const size = note.shape === 'circle' ? { w: 150, h: 150 } : { w: 168, h: 130 }
  return {
    left: `${note.x}px`,
    top: `${note.y}px`,
    width: `${size.w}px`,
    height: `${size.h}px`,
  }
}

function onPointerDown(event: PointerEvent, note: StickyNote): void {
  if (event.button !== 0) return
  dragging.value = {
    id: note.id,
    pointerX: event.clientX,
    pointerY: event.clientY,
    originX: note.x,
    originY: note.y,
  }
  // 捕获指针，避免拖出便签/画板后丢失 move/up 事件
  const target = event.currentTarget as HTMLElement
  target.setPointerCapture?.(event.pointerId)
}

function onPointerMove(event: PointerEvent): void {
  const d = dragging.value
  if (!d) return
  const rect = boardRef.value?.getBoundingClientRect()
  const maxX = rect ? Math.max(0, rect.width - MAX_W) : 2000
  const maxY = rect ? Math.max(0, rect.height - MAX_H) : 2000
  const x = clamp(d.originX + event.clientX - d.pointerX, 0, maxX)
  const y = clamp(d.originY + event.clientY - d.pointerY, 0, maxY)
  patchNote(d.id, { x, y })
}

function onPointerUp(): void {
  dragging.value = null
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value))
}
</script>

<template>
  <div class="sticky-board">
    <div class="board-toolbar">
      <div class="board-tip">
        <p>拖动便签顶部移动 · 点形状/色块切换 · 文字直接编辑</p>
        <label class="shape-picker">
          新便签形状：
          <select v-model="defaultShape" aria-label="新便签默认形状">
            <option v-for="s in STICKY_SHAPES" :key="s.key" :value="s.key">{{ s.label }}</option>
          </select>
        </label>
      </div>
      <div class="board-actions">
        <el-button size="small" :disabled="modelValue.length === 0" @click="clearNotes">清空</el-button>
        <el-button size="small" type="primary" @click="addNote">+ 新便签</el-button>
      </div>
    </div>

    <div
      ref="boardRef"
      class="board-canvas"
      @pointermove="onPointerMove"
      @pointerup="onPointerUp"
      @pointercancel="onPointerUp"
    >
      <div v-if="modelValue.length === 0" class="board-empty">
        空白画板，点「+ 新便签」开始摆放你的规则结构、组件清单……
      </div>
      <article
        v-for="note in modelValue"
        :key="note.id"
        class="sticky-note"
        :class="[`tone-${note.color}`, `shape-${note.shape}`]"
        :style="noteStyle(note)"
      >
        <header
          class="note-grip"
          @pointerdown="onPointerDown($event, note)"
          @pointerup="onPointerUp"
        >
          <span class="grip-dots" aria-hidden="true">⠿</span>
          <div class="grip-actions">
            <button
              type="button"
              class="shape-btn"
              :title="`切换形状（当前：${STICKY_SHAPES.find((s) => s.key === note.shape)?.label}）`"
              @pointerdown.stop
              @click.stop="cycleShape(note)"
            >{{ SHAPE_ICON[note.shape] }}</button>
            <!-- pointerdown.stop 阻止冒泡到 grip，否则 setPointerCapture 会劫持 click -->
            <button
              type="button"
              class="note-del"
              title="删除便签"
              @pointerdown.stop
              @click.stop="removeNote(note.id)"
            >×</button>
          </div>
        </header>
        <textarea
          class="note-text"
          :value="note.text"
          placeholder="写点什么……"
          @input="patchNote(note.id, { text: ($event.target as HTMLTextAreaElement).value })"
        />
        <footer class="note-colors">
          <button
            v-for="color in STICKY_COLORS"
            :key="color.key"
            type="button"
            class="color-dot"
            :class="[`tone-${color.key}`, { active: note.color === color.key }]"
            :title="color.label"
            :aria-label="color.label"
            @pointerdown.stop
            @click.stop="patchNote(note.id, { color: color.key as StickyColor })"
          />
        </footer>
      </article>
    </div>
  </div>
</template>

<style scoped>
.sticky-board {
  width: 100%;
}

.board-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}
.board-tip {
  margin: 0;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.7;
}
.shape-picker {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.shape-picker select {
  padding: 3px 8px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-2);
  color: var(--ink);
  font-family: var(--font-body);
  font-size: 12px;
  cursor: pointer;
}
.board-actions {
  display: flex;
  gap: 6px;
  flex: none;
}

.board-canvas {
  position: relative;
  height: 340px;
  overflow: hidden;
  border: 1px dashed var(--line);
  border-radius: var(--radius);
  background-color: var(--well-bg);
  background-image: radial-gradient(var(--line) 0.8px, transparent 0.8px);
  background-size: 18px 18px;
  touch-action: none;
}
.board-empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0 24px;
  color: var(--muted);
  font-size: 13px;
  text-align: center;
}

.sticky-note {
  position: absolute;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  box-shadow: var(--shadow-2);
  color: #2b2320; /* 纸色固定为浅色，深色字在深浅主题下都可读 */
}

/* 形状 */
.shape-sticky { border-radius: 2px 2px 8px 2px; }
.shape-square { border-radius: 0; }
.shape-circle { border-radius: 50%; }
.shape-round { border-radius: 18px; }

/* 圆形内边距加大，避免文字/色块溢出圆边 */
.shape-circle .note-grip { padding: 16px 22px 0; }
.shape-circle .note-text { padding: 6px 30px; text-align: center; }
.shape-circle .note-colors { padding: 4px 26px 16px; gap: 4px; }

/* 纸色：装饰性物件，不随主题反转，保证文字对比度 */
.tone-yellow { background: #fdf3b8; }
.tone-pink { background: #ffd9e2; }
.tone-blue { background: #d4e8fb; }
.tone-green { background: #d7f2d3; }
.tone-purple { background: #e8dbfb; }

.note-grip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 3px 6px 0 8px;
  cursor: grab;
  user-select: none;
}
.note-grip:active {
  cursor: grabbing;
}
.grip-dots {
  font-size: 13px;
  line-height: 1;
  opacity: 0.55;
}
.grip-actions {
  display: flex;
  align-items: center;
  gap: 2px;
}
.shape-btn,
.note-del {
  border: none;
  background: transparent;
  color: inherit;
  cursor: pointer;
  opacity: 0.55;
}
.shape-btn {
  font-size: 12px;
  line-height: 1;
  padding: 0 3px;
}
.note-del {
  font-size: 16px;
  line-height: 1;
  padding: 0 2px;
}
.shape-btn:hover,
.note-del:hover {
  opacity: 1;
}

.note-text {
  flex: 1;
  min-height: 0;
  box-sizing: border-box;
  width: 100%;
  padding: 4px 10px;
  border: none;
  outline: none;
  resize: none;
  background: transparent;
  color: inherit;
  font-family: var(--font-body);
  font-size: 13px;
  line-height: 1.5;
}
.note-text::placeholder {
  color: rgba(43, 35, 32, 0.45);
}

.note-colors {
  display: flex;
  gap: 5px;
  padding: 4px 10px 8px;
}
.color-dot {
  width: 13px;
  height: 13px;
  padding: 0;
  border: 1px solid rgba(43, 35, 32, 0.2);
  border-radius: 50%;
  cursor: pointer;
}
.color-dot.active {
  outline: 2px solid rgba(43, 35, 32, 0.7);
  outline-offset: 1px;
}
</style>
