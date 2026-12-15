<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'

import { getMechanisms, getSamples, type MechanismDetail, type RemixResponse, type SampleEntry } from '@/api/design'
import SamplesPanel from './SamplesPanel.vue'
import MechanismsPanel from './MechanismsPanel.vue'
import WorkbenchPanel from './WorkbenchPanel.vue'
import RemixPanel from './RemixPanel.vue'
import MyDraftsPanel from './MyDraftsPanel.vue'
import MyWorksPanel from './MyWorksPanel.vue'
import DesignChatPanel from './DesignChatPanel.vue'
import { draftDetailToFlow, type WorkbenchDraftState } from './draftContent'
import type { FlowState } from './flowEngine'

const router = useRouter()
const samples = ref<SampleEntry[]>([])
const mechanisms = ref<MechanismDetail[]>([])
const tab = ref('samples')
/** 重组 → 工作台的共享草案（无状态：仅内存传递，刷新即走） */
const draft = ref<RemixResponse | null>(null)
/** 草稿 → 工作台的整页状态；与 draft 互斥 */
const loadedDraft = ref<WorkbenchDraftState | null>(null)
/** 草稿 → 对话设计的会话快照；与 loadedDraft 互斥 */
const loadedFlow = ref<FlowState | null>(null)
/** 任意面板存草稿后自增，促使「我的草稿」懒加载面板刷新列表 */
const draftsKey = ref(0)

function onSendToWorkbench(d: RemixResponse) {
  draft.value = { ...d }
  loadedDraft.value = null
  tab.value = 'workbench'
}

/** 草稿整页载入工作台 */
function onOpenInWorkbench(state: WorkbenchDraftState) {
  loadedDraft.value = { ...state }
  loadedFlow.value = null
  draft.value = null
  tab.value = 'workbench'
}

/** 草稿 → 对话设计续聊 */
async function onOpenInChat(id: number) {
  try {
    const { getDraft } = await import('@/api/designer')
    const detail = await getDraft(id)
    loadedFlow.value = draftDetailToFlow(detail)
    loadedDraft.value = null
    draft.value = null
    tab.value = 'chat'
    if (!loadedFlow.value) ElMessage.info('这份草稿没有对话记录，已开始新设计')
  } catch (e) {
    ElMessage.error((e as Error).message)
  }
}

/** 存草稿成功：刷新草稿列表（key 变化强制懒加载面板重新挂载拉取） */
function onDraftSaved() {
  draftsKey.value += 1
}

onMounted(async () => {
  try {
    const [s, m] = await Promise.all([getSamples(), getMechanisms()])
    samples.value = s
    mechanisms.value = m
  } catch (e) {
    ElMessage.error((e as Error).message)
  }
})
</script>

<template>
  <div class="design-page">
    <header class="design-head">
      <div class="design-head-top">
        <h1>设计工作台</h1>
        <button type="button" class="back-lobby" @click="router.push('/lobby')">
          <span aria-hidden="true">←</span> 返回大厅
        </button>
      </div>
      <p class="notice">
        对话式设计（7 阶段带确认点） · 草稿云端保存 · 作品投稿 · 样本 · 机制 · 数值模拟工作台
      </p>
    </header>
    <el-tabs v-model="tab">
      <el-tab-pane label="对话设计" name="chat" lazy>
        <DesignChatPanel
          :samples="samples"
          :mechanisms="mechanisms"
          :loaded-flow="loadedFlow"
          @draft-saved="onDraftSaved"
          @send-to-workbench="onOpenInWorkbench"
        />
      </el-tab-pane>
      <el-tab-pane label="我的草稿" name="drafts" lazy>
        <MyDraftsPanel
          :key="draftsKey"
          @open-in-workbench="onOpenInWorkbench"
          @open-in-chat="onOpenInChat"
        />
      </el-tab-pane>
      <el-tab-pane label="作品投稿" name="works" lazy>
        <MyWorksPanel />
      </el-tab-pane>
      <el-tab-pane label="关键词重组" name="remix">
        <RemixPanel :mechanisms="mechanisms" @send-to-workbench="onSendToWorkbench" @draft-saved="onDraftSaved" />
      </el-tab-pane>
      <el-tab-pane label="样本库" name="samples">
        <SamplesPanel :samples="samples" :mechanisms="mechanisms" />
      </el-tab-pane>
      <el-tab-pane label="机制库" name="mechanisms">
        <MechanismsPanel :mechanisms="mechanisms" />
      </el-tab-pane>
      <el-tab-pane label="模拟工作台" name="workbench">
        <WorkbenchPanel
          :samples="samples"
          :mechanisms="mechanisms"
          :draft="draft"
          :loaded-draft="loadedDraft"
          @draft-saved="onDraftSaved"
        />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style scoped>
.design-page {
  max-width: 1180px;
  margin: 0 auto;
  padding: 28px 24px 60px;
  color: var(--ink);
}
.design-head-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}
.design-head h1 {
  font-family: var(--font-display);
  font-size: 26px;
  margin: 0 0 6px;
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  color: var(--ink);
}
.back-lobby {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 14px;
  margin-bottom: 6px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface-2);
  color: var(--ink);
  font-family: var(--font-body);
  font-size: 13px;
  cursor: pointer;
  transition:
    border-color 0.18s ease,
    color 0.18s ease,
    transform 0.18s ease;
}
.back-lobby:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
  transform: translateY(-1px);
}
.back-lobby:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}
.notice {
  color: var(--muted);
  font-size: 13px;
  margin: 0 0 18px;
}
</style>