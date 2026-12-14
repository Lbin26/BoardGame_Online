<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'

import {
  listMessages,
  markAllRead,
  markMessageRead,
  sendMessage,
  type InboxMessage,
} from '@/api/inbox'
import {
  handleAllFeedback,
  handleFeedback,
  listAllFeedback,
  listMyFeedback,
  type FeedbackVo,
} from '@/api/feedback'
import { isSuperAdmin } from '@/constants/admin'
import { useUserStore } from '@/store/user'
import { useSystemNotices } from '@/composables/useSystemNotices'

const userStore = useUserStore()

const userName = computed(() => userStore.userInfo?.userName ?? '')
const nickName = computed(() => userStore.userInfo?.nickName ?? '')
const admin = computed(() => isSuperAdmin(userStore.roleGroup))

// DiceGo 平台通知：与大厅「平台消息」共用 sys_message 数据源
const {
  notices: systemNotices,
  unread: systemUnread,
  refresh: refreshNotices,
  openNotice,
  readAll: readAllNotices,
  publish: publishNotice,
} = useSystemNotices()

const open = ref(false)
const tab = ref<'inbox' | 'mine' | 'admin'>('inbox')
const messages = ref<InboxMessage[]>([])
/** 管理员视角：全部用户意见（后端） */
const opinions = ref<FeedbackVo[]>([])
/** 用户视角：我提交过的意见（后端） */
const myFeedback = ref<FeedbackVo[]>([])
const feedbackLoading = ref(false)

/**
 * 总未读 = 系统通知 + 私信 + 管理员待查看意见。
 *
 * 意见统一以 opinion.status 为准：意见管理页点击后会把它置为已查看，
 * 红点必须同步消失；不再单独读意见类通知的 read，避免两套状态漂移。
 */
const unread = computed(() => {
  const personal = messages.value.filter((m) => !m.read).length
  const opinionUnread = admin.value ? opinions.value.filter((o) => o.status === 0).length : 0
  return systemUnread.value + personal + opinionUnread
})

const recipient = ref('')
const draft = ref('')
const sending = ref(false)

// 管理员发布系统通知表单
const noticeTitle = ref('')
const noticeContent = ref('')
const publishing = ref(false)

/** 管理员意见从后端拉取（跨用户、跨设备可见） */
async function refreshLocal(): Promise<void> {
  messages.value = listMessages(userName.value)
  if (admin.value) {
    try {
      opinions.value = await listAllFeedback()
    } catch (error) {
      ElMessage.error((error as Error).message || '用户意见加载失败')
    }
  }
}

/** 用户查看自己提交过的意见 */
async function refreshMine(): Promise<void> {
  if (!userName.value) {
    myFeedback.value = []
    return
  }
  feedbackLoading.value = true
  try {
    myFeedback.value = await listMyFeedback()
  } catch (error) {
    ElMessage.error((error as Error).message || '我的反馈加载失败')
  } finally {
    feedbackLoading.value = false
  }
}

function refresh(): void {
  void refreshLocal()
  void refreshNotices()
  if (tab.value === 'mine') void refreshMine()
}

onMounted(() => void refreshLocal())

function switchTab(next: 'inbox' | 'mine' | 'admin'): void {
  tab.value = next
  if (next === 'mine') void refreshMine()
  if (next === 'admin' && admin.value) void refreshLocal()
}

/** 展开面板：同步未读列表；管理员默认落在通知页 */
function toggle(): void {
  open.value = !open.value
  if (open.value) refresh()
}

function openMessage(message: InboxMessage): void {
  if (!message.read) {
    markMessageRead(message.id)
    refreshLocal()
  }
}

async function readAll(): Promise<void> {
  markAllRead(userName.value)
  if (admin.value) {
    try {
      await handleAllFeedback()
      opinions.value = await listAllFeedback()
    } catch (error) {
      ElMessage.error((error as Error).message || '意见处理失败')
    }
  }
  readAllNotices()
  void refreshLocal()
}

async function handleSend(): Promise<void> {
  const to = recipient.value.trim()
  const content = draft.value.trim()
  if (!to || !content) {
    ElMessage.warning('请填写收件人和内容')
    return
  }
  if (!userName.value) {
    ElMessage.warning('请先登录')
    return
  }
  sending.value = true
  try {
    sendMessage(userName.value, nickName.value, to, content)
    draft.value = ''
    ElMessage.success('消息已发送')
    refreshLocal()
  } finally {
    sending.value = false
  }
}

async function handlePublishNotice(): Promise<void> {
  const title = noticeTitle.value.trim()
  const content = noticeContent.value.trim()
  if (!title || !content) {
    ElMessage.warning('请填写通知标题和内容')
    return
  }
  publishing.value = true
  try {
    await publishNotice(title, content)
    noticeTitle.value = ''
    noticeContent.value = ''
    ElMessage.success('系统通知已发布给全体用户')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '发布失败')
  } finally {
    publishing.value = false
  }
}

async function handleOpinion(opinion: FeedbackVo): Promise<void> {
  if (opinion.status !== 0) return
  try {
    await handleFeedback(opinion.id)
    opinion.status = 1
  } catch (error) {
    ElMessage.error((error as Error).message || '标记已查看失败')
  }
}

function formatTime(iso: string | null): string {
  if (!iso) return ''
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return iso
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function kindLabel(kind: InboxMessage['kind']): string {
  return { system: '系统', chat: '私信', opinion: '意见' }[kind]
}
</script>

<template>
  <div class="message-center" @keydown.esc="open = false">
    <button
      type="button"
      class="mail-trigger"
      :aria-expanded="open"
      aria-label="消息通知"
      :title="admin ? '消息通知 · 管理员' : '消息通知'"
      @click="toggle"
    >
      <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
        <path
          d="M3 6.5A2.5 2.5 0 0 1 5.5 4h13A2.5 2.5 0 0 1 21 6.5v11a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 17.5v-11Z"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
          stroke-linejoin="round"
        />
        <path
          d="m3.6 6.2 8.4 6.4 8.4-6.4"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </svg>
      <span v-if="unread > 0" class="mail-badge">{{ unread > 99 ? '99+' : unread }}</span>
    </button>

    <div v-if="open" class="mail-panel" role="dialog" aria-label="消息中心">
      <header class="mail-head">
        <div class="mail-tabs">
          <button
            type="button"
            :class="{ active: tab === 'inbox' }"
            @click="switchTab('inbox')"
          >
            通知 <span v-if="unread" class="tab-dot"></span>
          </button>
          <button
            type="button"
            :class="{ active: tab === 'mine' }"
            @click="switchTab('mine')"
          >
            我的反馈
          </button>
          <button
            v-if="admin"
            type="button"
            :class="{ active: tab === 'admin' }"
            @click="switchTab('admin')"
          >
            意见管理
          </button>
        </div>
        <button type="button" class="mail-close" aria-label="关闭" @click="open = false">×</button>
      </header>

      <!-- 通知 / 发送 -->
      <template v-if="tab === 'inbox'">
        <div class="mail-list">
          <!-- DiceGo 平台通知：超管公告 + 版本更新 -->
          <button
            v-for="notice in systemNotices"
            :key="'sys-' + notice.id"
            type="button"
            class="mail-item"
            :class="{ unread: !notice.read }"
            @click="openNotice(notice)"
          >
            <span class="mail-item-top">
              <span class="mail-kind kind-system">DiceGo</span>
              <b>{{ notice.title }}</b>
              <time>{{ formatTime(notice.createdAt) }}</time>
            </span>
            <span class="mail-item-body">{{ notice.content }}</span>
            <span class="mail-item-from">来自 DiceGo 平台</span>
          </button>
          <!-- 私信（本地） -->
          <button
            v-for="message in messages"
            :key="message.id"
            type="button"
            class="mail-item"
            :class="{ unread: !message.read }"
            @click="openMessage(message)"
          >
            <span class="mail-item-top">
              <span class="mail-kind" :class="`kind-${message.kind}`">{{ kindLabel(message.kind) }}</span>
              <b>{{ message.title }}</b>
              <time>{{ formatTime(message.createdAt) }}</time>
            </span>
            <span class="mail-item-body">{{ message.content }}</span>
            <span class="mail-item-from">来自 {{ message.fromName }}</span>
          </button>
          <p v-if="systemNotices.length === 0 && messages.length === 0" class="mail-empty">暂无消息</p>
        </div>

        <div class="mail-all-read">
          <button type="button" class="link-btn" :disabled="unread === 0" @click="readAll">
            全部标为已读
          </button>
        </div>

        <form class="mail-compose" @submit.prevent="handleSend">
          <p class="compose-title">发送消息</p>
          <input v-model="recipient" type="text" placeholder="收件人用户名" maxlength="30" autocomplete="off" />
          <textarea v-model="draft" placeholder="写点什么…" maxlength="300" rows="2"></textarea>
          <button type="submit" class="compose-send" :disabled="sending">发送</button>
        </form>
      </template>

      <!-- 用户：我提交过的意见（后端按登录态隔离） -->
      <template v-else-if="tab === 'mine'">
        <div v-loading="feedbackLoading" class="mail-list">
          <div v-for="item in myFeedback" :key="item.id" class="mail-item mine-feedback-item">
            <span class="mail-item-top">
              <b>我提交的意见</b>
              <span class="mail-kind" :class="item.status === 1 ? 'kind-system' : 'kind-opinion'">
                {{ item.status === 1 ? '已查看' : '待查看' }}
              </span>
              <time>{{ formatTime(item.createTime) }}</time>
            </span>
            <span class="mail-item-body">{{ item.content }}</span>
          </div>
          <p v-if="!feedbackLoading && myFeedback.length === 0" class="mail-empty">
            {{ userName ? '你还没有提交过意见' : '请先登录后再查看' }}
          </p>
        </div>
        <p class="admin-tip">这里是你提交过的全部意见；处理状态由管理员在「意见管理」中更新。</p>
      </template>

      <!-- 管理员：意见管理 -->
      <template v-else>
        <div class="mail-list">
          <button
            v-for="opinion in opinions"
            :key="opinion.id"
            type="button"
            class="mail-item"
            :class="{ unread: opinion.status === 0 }"
            @click="handleOpinion(opinion)"
          >
            <span class="mail-item-top">
              <b>{{ opinion.nickName }}</b>
              <span class="mail-kind" :class="opinion.status === 1 ? 'kind-system' : 'kind-opinion'">
                {{ opinion.status === 1 ? '已查看' : '待查看' }}
              </span>
              <time>{{ formatTime(opinion.createTime) }}</time>
            </span>
            <span class="mail-item-body">{{ opinion.content }}</span>
            <span class="mail-item-from">@{{ opinion.userName }}</span>
          </button>
          <p v-if="opinions.length === 0" class="mail-empty">暂无用户意见</p>
        </div>

        <form class="notice-compose" @submit.prevent="handlePublishNotice">
          <p class="compose-title">发布系统通知</p>
          <input
            v-model="noticeTitle"
            type="text"
            placeholder="通知标题（如：版本更新）"
            maxlength="50"
            autocomplete="off"
          />
          <textarea
            v-model="noticeContent"
            placeholder="通知内容，将推送给全体用户…"
            maxlength="1000"
            rows="3"
          ></textarea>
          <button type="submit" class="compose-send" :disabled="publishing">
            {{ publishing ? '发布中…' : '发布给全体用户' }}
          </button>
        </form>
        <p class="admin-tip">管理员 {{ nickName || userName }} 可查看全部用户意见，并向全体用户发布系统通知。</p>
      </template>
    </div>
  </div>
</template>

<style scoped lang="scss">
.message-center {
  position: relative;
}
.mail-trigger {
  position: relative;
  width: 36px;
  height: 36px;
  display: grid;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: 50%;
  background: var(--surface-2);
  color: var(--muted);
  cursor: pointer;
  transition: color 0.2s var(--ease), border-color 0.2s var(--ease);
  &:hover {
    color: var(--color-primary);
    border-color: var(--color-primary);
  }
}
.mail-badge {
  position: absolute;
  top: -4px;
  right: -4px;
  min-width: 17px;
  height: 17px;
  padding: 0 4px;
  border-radius: 999px;
  background: var(--color-primary);
  color: #fff;
  font-size: 10px;
  line-height: 17px;
  text-align: center;
  border: 2px solid var(--surface-3);
}
.mail-panel {
  position: absolute;
  top: calc(100% + 10px);
  right: 0;
  z-index: 100;
  width: min(360px, 90vw);
  background: var(--surface-3);
  border: 1px solid var(--line);
  border-radius: 12px;
  box-shadow: var(--shadow-2);
  overflow: hidden;
}
.mail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 14px;
  border-bottom: 1px solid var(--line);
}
.mail-tabs {
  display: flex;
  gap: 16px;
  button {
    border: 0;
    background: transparent;
    color: var(--muted);
    font: inherit;
    font-size: 14px;
    padding: 12px 0;
    cursor: pointer;
    border-bottom: 2px solid transparent;
    &.active {
      color: var(--color-primary);
      border-bottom-color: var(--color-primary);
    }
  }
}
.tab-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--color-primary);
  vertical-align: middle;
}
.mail-close {
  border: 0;
  background: transparent;
  color: var(--muted);
  font-size: 22px;
  cursor: pointer;
}
.mail-list {
  max-height: 320px;
  overflow-y: auto;
  /* 平滑跟随、触底回弹不穿透到页面；细滚动条随时间主题变色 */
  scroll-behavior: smooth;
  overscroll-behavior: contain;
  scrollbar-width: thin;
  scrollbar-color: var(--scroll-thumb) transparent;

  &::-webkit-scrollbar {
    width: 6px;
  }
  &::-webkit-scrollbar-track {
    background: transparent;
  }
  &::-webkit-scrollbar-thumb {
    background: var(--scroll-thumb);
    border-radius: 6px;
    transition: background 0.2s;
  }
  &::-webkit-scrollbar-thumb:hover {
    background: var(--scroll-thumb-hover);
  }
}
.mail-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
  padding: 12px 14px;
  border: 0;
  border-bottom: 1px solid var(--line);
  background: transparent;
  color: var(--ink);
  font: inherit;
  text-align: left;
  cursor: pointer;
  &:hover {
    background: var(--surface-2);
  }
  &.unread {
    background: var(--accent-soft);
  }
}
.mine-feedback-item {
  cursor: default;
}
.mail-item-top {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  b {
    font-size: 14px;
  }
  time {
    margin-left: auto;
    font-size: 11px;
    color: var(--muted);
    font-variant-numeric: tabular-nums;
  }
}
.mail-kind {
  font-size: 10px;
  padding: 1px 7px;
  border-radius: 999px;
  border: 1px solid var(--line);
  color: var(--muted);
  flex: none;
}
.kind-system {
  color: #6fa8dc;
  border-color: currentColor;
}
.kind-chat {
  color: #4f9d69;
  border-color: currentColor;
}
.kind-opinion {
  color: #e0a53a;
  border-color: currentColor;
}
.mail-item-body {
  font-size: 13px;
  color: var(--muted);
  line-height: 1.5;
}
.mail-item-from {
  font-size: 11px;
  color: var(--muted);
}
.mail-empty {
  margin: 0;
  padding: 32px 0;
  text-align: center;
  font-size: 13px;
  color: var(--muted);
}
.mail-all-read {
  display: flex;
  justify-content: flex-end;
  padding: 8px 14px;
  border-bottom: 1px solid var(--line);
}
.link-btn {
  border: 0;
  background: transparent;
  color: var(--color-primary);
  font: inherit;
  font-size: 12px;
  cursor: pointer;
  &:disabled {
    color: var(--muted);
    cursor: default;
  }
}
.mail-compose,
.notice-compose {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px 14px;
  background: var(--surface-2);
}
.compose-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
}
.mail-compose input,
.mail-compose textarea,
.notice-compose input,
.notice-compose textarea {
  width: 100%;
  box-sizing: border-box;
  background: var(--input-bg);
  border: 1px solid var(--line);
  border-radius: 8px;
  color: var(--ink);
  font: inherit;
  font-size: 13px;
  padding: 8px 10px;
  resize: vertical;
  &::placeholder {
    color: var(--muted);
  }
}
.compose-send {
  align-self: flex-end;
  border: 0;
  border-radius: 8px;
  background: var(--color-primary);
  color: #fff;
  font: inherit;
  font-size: 13px;
  padding: 6px 18px;
  cursor: pointer;
  &:disabled {
    opacity: 0.5;
    cursor: default;
  }
}
.admin-tip {
  margin: 0;
  padding: 10px 14px;
  font-size: 11px;
  color: var(--muted);
  border-top: 1px solid var(--line);
}
</style>
