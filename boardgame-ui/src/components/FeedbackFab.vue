<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'

import { listMyFeedback, submitFeedback, type FeedbackVo } from '@/api/feedback'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()

const userName = computed(() => userStore.userInfo?.userName ?? '')

const open = ref(false)
const view = ref<'write' | 'mine'>('write')
const content = ref('')
const submitting = ref(false)
const myList = ref<FeedbackVo[]>([])
const loadingMine = ref(false)

const canSubmit = computed(() => !!userName.value)

function switchView(next: 'write' | 'mine'): void {
  view.value = next
  if (next === 'mine') void loadMine()
}

async function loadMine(): Promise<void> {
  if (!userName.value) {
    myList.value = []
    return
  }
  loadingMine.value = true
  try {
    myList.value = await listMyFeedback()
  } catch (error) {
    ElMessage.error((error as Error).message || '我的反馈加载失败')
  } finally {
    loadingMine.value = false
  }
}

async function submit(): Promise<void> {
  const text = content.value.trim()
  if (!text) {
    ElMessage.warning('请先写下你的意见')
    return
  }
  if (!userName.value) {
    ElMessage.warning('请先登录再提交意见')
    return
  }
  submitting.value = true
  try {
    await submitFeedback(text)
    content.value = ''
    ElMessage.success('感谢反馈，管理员会尽快查看')
    // 提交后直接切到「我的反馈」，让用户立刻看到自己刚发的意见与处理状态
    view.value = 'mine'
    await loadMine()
  } catch (error) {
    ElMessage.error((error as Error).message || '意见提交失败')
  } finally {
    submitting.value = false
  }
}

function formatTime(value: string | null): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}
</script>

<template>
  <div class="feedback-fab" @keydown.esc="open = false">
    <transition name="fab">
      <section v-if="open" class="feedback-card">
        <header class="feedback-head">
          <div class="feedback-tabs">
            <button
              type="button"
              :class="{ active: view === 'write' }"
              @click="switchView('write')"
            >发送意见</button>
            <button
              type="button"
              :class="{ active: view === 'mine' }"
              @click="switchView('mine')"
            >我的反馈</button>
          </div>
          <button type="button" class="feedback-close" aria-label="收起" @click="open = false">×</button>
        </header>

        <form v-if="view === 'write'" class="feedback-body" @submit.prevent="submit">
          <p class="feedback-desc">告诉我们你想改进的地方，平台超级管理员会看到每一条意见。</p>
          <textarea
            v-model="content"
            placeholder="例如：希望增加某个桌游、优化房间匹配…"
            maxlength="300"
            rows="3"
            autofocus
          ></textarea>
          <div class="feedback-foot">
            <span class="feedback-count">{{ content.length }}/300</span>
            <button type="submit" class="feedback-submit" :disabled="submitting || !canSubmit">
              {{ submitting ? '提交中…' : '提交意见' }}
            </button>
          </div>
          <p v-if="!canSubmit" class="feedback-login-hint">请先登录后再提交意见</p>
        </form>

        <div v-else v-loading="loadingMine" class="feedback-mine">
          <div v-for="item in myList" :key="item.id" class="mine-item">
            <div class="mine-top">
              <span class="mine-status" :class="item.status === 1 ? 'done' : 'pending'">
                {{ item.status === 1 ? '已查看' : '待查看' }}
              </span>
              <time>{{ formatTime(item.createTime) }}</time>
            </div>
            <p class="mine-content">{{ item.content }}</p>
          </div>
          <p v-if="!loadingMine && myList.length === 0" class="mine-empty">
            {{ userName ? '你还没有提交过意见' : '登录后即可查看自己提交的意见' }}
          </p>
        </div>
      </section>
    </transition>

    <button
      type="button"
      class="feedback-trigger"
      :aria-expanded="open"
      :title="open ? '收起意见窗口' : '发送意见'"
      @click="open = !open"
    >
      <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
        <path
          d="M20 15a3 3 0 0 1-3 3H8l-4 3V6a3 3 0 0 1 3-3h10a3 3 0 0 1 3 3v9Z"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
          stroke-linejoin="round"
        />
        <path d="M8 9h8M8 13h5" stroke="currentColor" stroke-width="2" stroke-linecap="round" />
      </svg>
      <span>发送意见</span>
    </button>
  </div>
</template>

<style scoped lang="scss">
.feedback-fab {
  position: fixed;
  right: 20px;
  bottom: 20px;
  z-index: 45;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 10px;
}
.feedback-card {
  width: min(340px, calc(100vw - 40px));
  box-sizing: border-box;
  background: var(--surface-3);
  border: 1px solid var(--accent-line, var(--line));
  border-radius: 12px;
  box-shadow: var(--shadow-2);
  padding: 12px 16px 14px;
  color: var(--ink);
}
.feedback-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid var(--line);
}
.feedback-tabs {
  display: flex;
  gap: 14px;
  button {
    border: 0;
    border-bottom: 2px solid transparent;
    background: transparent;
    color: var(--muted);
    font: inherit;
    font-size: 13px;
    padding: 8px 0;
    cursor: pointer;
    &.active {
      color: var(--color-primary);
      border-bottom-color: var(--color-primary);
    }
  }
}
.feedback-close {
  border: 0;
  background: transparent;
  color: var(--muted);
  font-size: 22px;
  cursor: pointer;
}
.feedback-body {
  padding-top: 4px;
}
.feedback-desc {
  margin: 8px 0 10px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--muted);
}
.feedback-card textarea {
  width: 100%;
  box-sizing: border-box;
  background: var(--input-bg);
  border: 1px solid var(--line);
  border-radius: 8px;
  color: var(--ink);
  font: inherit;
  font-size: 13px;
  padding: 10px;
  resize: vertical;
  &::placeholder {
    color: var(--muted);
  }
  &:focus {
    border-color: var(--color-primary);
    outline: none;
  }
}
.feedback-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}
.feedback-count {
  font-size: 11px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}
.feedback-submit {
  border: 0;
  border-radius: 8px;
  background: var(--color-primary);
  color: #fff;
  font: inherit;
  font-size: 13px;
  padding: 7px 18px;
  cursor: pointer;
  &:disabled {
    opacity: 0.5;
    cursor: default;
  }
}
.feedback-login-hint {
  margin: 8px 0 0;
  font-size: 11px;
  color: var(--muted);
}
.feedback-mine {
  max-height: 260px;
  overflow-y: auto;
  padding-top: 6px;
}
.mine-item {
  padding: 10px 0;
  border-bottom: 1px solid var(--line);
  &:last-child {
    border-bottom: 0;
  }
}
.mine-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  time {
    font-size: 11px;
    color: var(--muted);
    font-variant-numeric: tabular-nums;
  }
}
.mine-status {
  font-size: 10px;
  padding: 1px 7px;
  border-radius: 999px;
  border: 1px solid var(--line);
  &.pending {
    color: var(--color-primary);
    border-color: var(--color-primary);
  }
  &.done {
    color: var(--muted);
  }
}
.mine-content {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.5;
  color: var(--ink);
  white-space: pre-wrap;
  word-break: break-word;
}
.mine-empty {
  margin: 0;
  padding: 28px 0;
  text-align: center;
  font-size: 12px;
  color: var(--muted);
}
.feedback-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 10px 16px;
  border: 1px solid var(--color-primary);
  border-radius: 999px;
  background: var(--color-primary);
  color: #fff;
  font: inherit;
  font-size: 14px;
  font-weight: 600;
  box-shadow: var(--shadow-1);
  cursor: pointer;
  transition: transform 0.2s var(--ease), box-shadow 0.2s var(--ease);
  &:hover {
    transform: translateY(-2px);
    box-shadow: var(--shadow-2);
  }
}
.fab-enter-active,
.fab-leave-active {
  transition: opacity 0.2s var(--ease), transform 0.2s var(--ease);
}
.fab-enter-from,
.fab-leave-to {
  opacity: 0;
  transform: translateY(8px);
}
@media (prefers-reduced-motion: reduce) {
  .feedback-trigger,
  .fab-enter-active,
  .fab-leave-active {
    transition: none;
  }
}
</style>
