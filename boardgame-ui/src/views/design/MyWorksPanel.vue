<script setup lang="ts">
/** 作品投稿：投稿列表（含审核结果）+ 新建投稿，支持 pdf/md/word 附件。 */
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'

import {
  getDraft,
  listDrafts,
  listMyWorks,
  submitWork,
  uploadPoster,
  uploadWorkFile,
  type DesignerDraftVo,
  type DesignerSubmissionBody,
  type DesignerSubmissionVo,
} from '@/api/designer'
import { getToken } from '@/utils/request'
import { CLIENT_ID } from '@/constants/client'

const loading = ref(false)
const works = ref<DesignerSubmissionVo[]>([])
const drafts = ref<DesignerDraftVo[]>([])

const submitVisible = ref(false)
const saving = ref(false)
const uploading = ref(false)
const uploadingPoster = ref(false)
const form = reactive<DesignerSubmissionBody>({
  workName: '',
  description: '',
  gameText: '',
  fileOssId: null,
  fileName: null,
  posterOssId: null,
  posterName: null,
})

/** 允许的附件后缀，与后端 DicegoDesignerFileController 对齐 */
const ACCEPT_EXT = '.pdf,.md,.markdown,.txt,.doc,.docx'
/** 允许的海报图片后缀 */
const POSTER_EXT = '.jpg,.jpeg,.png,.gif,.webp'
const MAX_FILE_SIZE = 20 * 1024 * 1024

function formatTime(value: string | null): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}

function statusLabel(status: string): string {
  return { PENDING: '审核中', APPROVED: '已上架', REJECTED: '已拒绝' }[status] ?? status
}
function statusClass(status: string): string {
  return { PENDING: 'pending', APPROVED: 'approved', REJECTED: 'rejected' }[status] ?? ''
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const [w, d] = await Promise.all([listMyWorks(), listDrafts()])
    works.value = w
    drafts.value = d
  } catch (error) {
    ElMessage.error((error as Error).message || '投稿列表加载失败')
  } finally {
    loading.value = false
  }
}

function openSubmit(): void {
  form.workName = ''
  form.description = ''
  form.gameText = ''
  form.fileOssId = null
  form.fileName = null
  form.posterOssId = null
  form.posterName = null
  submitVisible.value = true
}

/** 选附件：先上传到服务器拿 ossId，投稿时随表单提交 */
async function onFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = '' // 允许重复选同一个文件
  if (!file) return
  if (file.size > MAX_FILE_SIZE) {
    ElMessage.error('附件不能超过 20MB')
    return
  }
  uploading.value = true
  try {
    const res = await uploadWorkFile(file)
    form.fileOssId = res.ossId
    form.fileName = res.fileName
    ElMessage.success('附件上传成功')
  } catch (error) {
    ElMessage.error((error as Error).message || '附件上传失败')
  } finally {
    uploading.value = false
  }
}

/** 带 token 下载已投稿附件 */
async function downloadFile(row: DesignerSubmissionVo): Promise<void> {
  if (!row.fileUrl) return
  try {
    const res = await fetch(row.fileUrl, {
      headers: {
        clientid: CLIENT_ID,
        Authorization: `Bearer ${getToken() ?? ''}`,
      },
    })
    if (!res.ok) throw new Error(`下载失败（${res.status}）`)
    const blob = await res.blob()
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = row.fileName || '作品附件'
    a.click()
    URL.revokeObjectURL(url)
  } catch (error) {
    ElMessage.error((error as Error).message || '附件下载失败')
  }
}

/**
 * 作品名称下拉选中草稿时，按名称带入规则全文。
 * 名称输入框本身用 el-select 的 allow-create，既可手输也可选草稿，两者合一。
 */
async function onWorkNameChange(name: string): Promise<void> {
  const picked = drafts.value.find((d) => d.name === name)
  if (!picked) return // 手输的新名称，不带入
  try {
    const detail = await getDraft(picked.id)
    form.gameText = detail.gameText ?? ''
  } catch (error) {
    ElMessage.error((error as Error).message || '草稿加载失败')
  }
}

/** 选海报：上传到服务器拿 ossId */
async function onPosterChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (file.size > MAX_FILE_SIZE) {
    ElMessage.error('海报不能超过 20MB')
    return
  }
  uploadingPoster.value = true
  try {
    const res = await uploadPoster(file)
    form.posterOssId = res.ossId
    form.posterName = res.fileName
    ElMessage.success('海报上传成功')
  } catch (error) {
    ElMessage.error((error as Error).message || '海报上传失败')
  } finally {
    uploadingPoster.value = false
  }
}

async function submit(): Promise<void> {
  const name = form.workName.trim()
  if (!name) {
    ElMessage.warning('请填写作品名称')
    return
  }
  saving.value = true
  try {
    await submitWork({
      workName: name,
      description: form.description,
      gameText: form.gameText,
      fileOssId: form.fileOssId,
      fileName: form.fileName,
      posterOssId: form.posterOssId,
      posterName: form.posterName,
    })
    ElMessage.success('投稿已提交，等待超级管理员审核')
    submitVisible.value = false
    void load()
  } catch (error) {
    ElMessage.error((error as Error).message || '投稿失败')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="works-panel" v-loading="loading">
    <div class="panel-bar">
      <p class="panel-hint">作品通过审核后将上架到平台，成为可被大家游玩的桌游。</p>
      <el-button type="primary" size="small" @click="openSubmit">+ 投稿作品</el-button>
    </div>

    <div v-if="works.length === 0" class="panel-empty">
      还没有投稿，点「投稿作品」提交你的第一个设计。
    </div>
    <ul v-else class="work-list">
      <li v-for="w in works" :key="w.id" class="work-item">
        <img v-if="w.posterUrl" class="work-poster" :src="w.posterUrl" :alt="w.workName + ' 海报'" />
        <div class="work-main">
          <div class="work-head">
            <span class="work-name">{{ w.workName }}</span>
            <span class="work-status" :class="statusClass(w.status)">{{ statusLabel(w.status) }}</span>
          </div>
          <p v-if="w.description" class="work-desc">{{ w.description }}</p>
          <div class="work-meta">
            提交于 {{ formatTime(w.createTime) }}
            <template v-if="w.reviewTime">· 审核于 {{ formatTime(w.reviewTime) }}</template>
          </div>
          <div v-if="w.fileUrl" class="work-attach">
            <button type="button" class="attach-link" @click="downloadFile(w)">
              📎 {{ w.fileName || '下载作品附件' }}
            </button>
          </div>
          <div v-if="w.reviewNote" class="work-note">审核意见：{{ w.reviewNote }}</div>
        </div>
      </li>
    </ul>

    <el-dialog
      v-model="submitVisible"
      title="投稿作品"
      width="min(680px, 94vw)"
      align-center
    >
      <el-form label-position="top">
        <el-form-item :label="drafts.length ? '作品名称（可输入，或从草稿带入）' : '作品名称'">
          <el-select
            v-model="form.workName"
            filterable
            allow-create
            default-first-option
            clearable
            :reserve-keyword="false"
            placeholder="输入作品名称，或选择草稿带入"
            style="width: 100%"
            @change="onWorkNameChange"
          >
            <el-option v-for="d in drafts" :key="d.id" :label="d.name" :value="d.name" />
          </el-select>
        </el-form-item>
        <el-form-item label="作品简介">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="一句话说清这个游戏讲什么、有什么特色"
          />
        </el-form-item>
        <el-form-item label="规则全文（选填）">
          <el-input
            v-model="form.gameText"
            type="textarea"
            :rows="8"
            placeholder="完整的规则文本；也可留空，仅投稿创意简介"
          />
        </el-form-item>
        <el-form-item label="作品附件（选填）">
          <div class="file-picker">
            <input
              type="file"
              :accept="ACCEPT_EXT"
              :disabled="uploading"
              @change="onFileChange"
            />
            <span v-if="uploading" class="file-hint">上传中…</span>
            <span v-else-if="form.fileName" class="file-hint attached">
              📎 {{ form.fileName }}（已上传，点「提交投稿」完成）
            </span>
            <span v-else class="file-hint">支持 pdf / md / txt / doc / docx，最大 20MB</span>
          </div>
        </el-form-item>
        <el-form-item label="作品海报（选填）">
          <div class="file-picker">
            <input
              type="file"
              :accept="POSTER_EXT"
              :disabled="uploadingPoster"
              @change="onPosterChange"
            />
            <span v-if="uploadingPoster" class="file-hint">上传中…</span>
            <span v-else-if="form.posterName" class="file-hint attached">
              🖼️ {{ form.posterName }}（已上传，点「提交投稿」完成）
            </span>
            <span v-else class="file-hint">支持 jpg / png / gif / webp，最大 20MB</span>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="submitVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">提交投稿</el-button>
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
.work-list {
  margin: 0;
  padding: 0;
  list-style: none;
}
.work-item {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  padding: 13px 15px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  margin-bottom: 10px;
  background: var(--surface-2);
}
.work-poster {
  width: 96px;
  height: 96px;
  flex: none;
  object-fit: cover;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--well-bg);
}
.work-main {
  min-width: 0;
  flex: 1;
}
.work-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.work-name {
  color: var(--ink);
  font-size: 15px;
  font-weight: 600;
}
.work-status {
  font-size: 12px;
  padding: 1px 10px;
  border-radius: 999px;
  border: 1px solid var(--line);
  color: var(--muted);
}
.work-status.approved {
  color: var(--ok);
  border-color: var(--ok);
}
.work-status.pending {
  color: var(--advance);
  border-color: var(--advance);
}
.work-status.rejected {
  color: var(--color-primary);
  border-color: var(--color-primary);
}
.work-desc {
  margin: 8px 0 0;
  color: var(--ink);
  font-size: 13px;
  line-height: 1.6;
}
.work-meta {
  margin-top: 6px;
  color: var(--muted);
  font-size: 12px;
}
.work-attach {
  margin-top: 6px;
}
.attach-link {
  border: none;
  background: none;
  padding: 0;
  color: var(--color-primary);
  font-size: 12px;
  cursor: pointer;
  text-decoration: underline;
}
.file-picker {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
}
.file-hint {
  font-size: 12px;
  color: var(--muted);
}
.file-hint.attached {
  color: var(--color-primary);
}
.work-note {
  margin-top: 8px;
  padding: 8px 10px;
  border-radius: var(--radius);
  background: var(--accent-soft);
  color: var(--ink);
  font-size: 12px;
  line-height: 1.6;
}
</style>
