<script setup lang="ts">
/** 设计者「我的草稿」：云端草稿列表 + 新建/编辑/删除，对接 designer 草稿接口。 */
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import {
  deleteDraft,
  getDraft,
  listDrafts,
  saveDraft,
  type DesignerDraftBody,
  type DesignerDraftDetail,
  type DesignerDraftVo,
} from '@/api/designer'
import StickyBoard from './StickyBoard.vue'
import { type StickyNote } from './stickyBoard'
import {
  draftDetailToWorkbench,
  parseDraftContent,
  serializeDraftContent,
  type WorkbenchSection,
  type WorkbenchDraftState,
} from './draftContent'

const emit = defineEmits<{
  'open-in-workbench': [state: WorkbenchDraftState]
  'open-in-chat': [id: number]
}>()

const loading = ref(false)
const drafts = ref<DesignerDraftVo[]>([])

const editVisible = ref(false)
const saving = ref(false)
const editForm = reactive<DesignerDraftBody>({
  id: null,
  name: '',
  gameText: '',
  configText: '',
})
/** 便签墙独立成数组，保存时序列化进 configText 信封 */
const boardNotes = ref<StickyNote[]>([])
/** 草稿里的工作台整页状态：便签编辑保存时原样带回，避免丢失报告/sim 配置 */
const editWorkbench = ref<WorkbenchSection | undefined>(undefined)

function formatTime(value: string | null): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}

async function load(): Promise<void> {
  loading.value = true
  try {
    drafts.value = await listDrafts()
  } catch (error) {
    ElMessage.error((error as Error).message || '草稿列表加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate(): void {
  editForm.id = null
  editForm.name = ''
  editForm.gameText = ''
  editForm.configText = ''
  boardNotes.value = []
  editWorkbench.value = undefined
  editVisible.value = true
}

async function openEdit(id: number): Promise<void> {
  try {
    const detail: DesignerDraftDetail = await getDraft(id)
    editForm.id = detail.id
    editForm.name = detail.name
    editForm.gameText = detail.gameText ?? ''
    editForm.configText = detail.configText ?? ''
    const content = parseDraftContent(detail.configText)
    boardNotes.value = content.board
    editWorkbench.value = content.workbench
    editVisible.value = true
  } catch (error) {
    ElMessage.error((error as Error).message || '草稿加载失败')
  }
}

/** 整页载入模拟工作台：带上游戏正文、sim 配置与报告，继续编辑后再整页保存 */
async function openInWorkbench(row: DesignerDraftVo): Promise<void> {
  try {
    const detail: DesignerDraftDetail = await getDraft(row.id)
    emit('open-in-workbench', draftDetailToWorkbench(detail))
  } catch (error) {
    ElMessage.error((error as Error).message || '草稿载入工作台失败')
  }
}

async function submit(): Promise<void> {
  const name = editForm.name.trim()
  if (!name) {
    ElMessage.warning('请填写草稿名称')
    return
  }
  saving.value = true
  try {
    await saveDraft({
      id: editForm.id,
      name,
      gameText: editForm.gameText,
      configText: serializeDraftContent({ board: boardNotes.value, workbench: editWorkbench.value }),
    })
    ElMessage.success(editForm.id ? '草稿已更新' : '草稿已创建')
    editVisible.value = false
    void load()
  } catch (error) {
    ElMessage.error((error as Error).message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function remove(row: DesignerDraftVo): Promise<void> {
  try {
    await ElMessageBox.confirm(`确定删除草稿「${row.name}」？此操作不可恢复。`, '删除草稿', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await deleteDraft(row.id)
    ElMessage.success('草稿已删除')
    void load()
  } catch (error) {
    ElMessage.error((error as Error).message || '删除失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="drafts-panel" v-loading="loading">
    <div class="panel-bar">
      <p class="panel-hint">云端保存 · 用彩色便签自由梳理规则结构，换设备登录也能继续设计。</p>
      <el-button type="primary" size="small" @click="openCreate">+ 新建草稿</el-button>
    </div>

    <div v-if="drafts.length === 0" class="panel-empty">
      还没有草稿，点「新建草稿」开始你的第一个设计。
    </div>
    <ul v-else class="draft-list">
      <li v-for="d in drafts" :key="d.id" class="draft-item">
        <div class="draft-info">
          <span class="draft-name">{{ d.name }}</span>
          <span class="draft-time">更新于 {{ formatTime(d.updateTime) }}</span>
        </div>
        <div class="draft-actions">
          <el-button link type="primary" size="small" @click="emit('open-in-chat', d.id)">对话续聊</el-button>
          <el-button link type="primary" size="small" @click="openInWorkbench(d)">工作台打开</el-button>
          <el-button link size="small" @click="openEdit(d.id)">编辑</el-button>
          <el-button link type="danger" size="small" @click="remove(d)">删除</el-button>
        </div>
      </li>
    </ul>

    <el-dialog
      v-model="editVisible"
      :title="editForm.id ? '编辑草稿' : '新建草稿'"
      width="min(820px, 94vw)"
      align-center
    >
      <el-form label-position="top">
        <el-form-item label="草稿名称">
          <el-input v-model="editForm.name" maxlength="100" placeholder="给你的设计起个名字" />
        </el-form-item>
        <el-form-item label="便签画板">
          <StickyBoard v-model="boardNotes" />
        </el-form-item>
        <el-form-item label="规则文本（选填，投稿时可带入）">
          <el-input
            v-model="editForm.gameText"
            type="textarea"
            :rows="4"
            placeholder="补充写下玩法、组件、胜利条件……（支持 YAML/自由文本）"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存草稿</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.panel-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}
.panel-hint {
  margin: 0;
  color: var(--muted);
  font-size: 13px;
}
.panel-empty {
  padding: 28px 12px;
  text-align: center;
  color: var(--muted);
  font-size: 13px;
  border: 1px dashed var(--line);
  border-radius: var(--radius);
}
.draft-list {
  margin: 0;
  padding: 0;
  list-style: none;
}
.draft-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  margin-bottom: 10px;
  background: var(--surface-2);
}
.draft-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.draft-name {
  color: var(--ink);
  font-size: 15px;
  font-weight: 600;
}
.draft-time {
  color: var(--muted);
  font-size: 12px;
}
.draft-actions {
  display: flex;
  gap: 4px;
  flex: none;
}
</style>
