<script setup lang="ts">
/**
 * 作品审核中心：作品投稿 / 审核日志。
 * 所有登录用户可投稿，仅超管可审核；审核意见拒绝时必填。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'

import {
  listAllWorks,
  listAudits,
  reviewDesignerWork,
  type DesignerAuditVo,
  type DesignerSubmissionVo,
} from '@/api/designer'
import { getToken } from '@/utils/request'
import { CLIENT_ID } from '@/constants/client'

const tab = ref('works')
const loading = reactive({ works: false, audits: false })

const works = ref<DesignerSubmissionVo[]>([])
const audits = ref<DesignerAuditVo[]>([])

/** 作品投稿筛选：状态 + 日期范围 + 关键字（作品名/简介/投稿人） */
const workFilter = reactive<{
  status: string
  dateRange: [string, string] | null
  keyword: string
}>({ status: '', dateRange: null, keyword: '' })

/** 审核日志筛选：结论 + 类型 + 日期范围 + 关键字 */
const auditFilter = reactive<{
  action: string
  bizType: string
  dateRange: [string, string] | null
  keyword: string
}>({ action: '', bizType: '', dateRange: null, keyword: '' })

/** 日期选择器中文快捷选项 */
function dateRangeOf(days: number): [Date, Date] {
  const end = new Date()
  const start = new Date()
  start.setDate(start.getDate() - days)
  return [start, end]
}
const dateShortcuts = [
  { text: '今天', value: () => dateRangeOf(0) },
  { text: '最近 7 天', value: () => dateRangeOf(6) },
  { text: '最近 30 天', value: () => dateRangeOf(29) },
]

/** 把后端 yyyy-MM-ddTHH:mm:ss / yyyy-MM-dd HH:mm:ss 统一成 yyyy-MM-dd，便于按日筛选 */
function dayOf(value: string | null): string {
  if (!value) return ''
  return value.slice(0, 10)
}

/** 日期范围命中：含起止当天 */
function inDateRange(value: string | null, range: [string, string] | null): boolean {
  if (!range || range.length !== 2) return true
  const day = dayOf(value)
  return !!day && day >= range[0] && day <= range[1]
}

const filteredWorks = computed(() => {
  const kw = workFilter.keyword.trim().toLowerCase()
  return works.value.filter((w) => {
    if (workFilter.status && w.status !== workFilter.status) return false
    if (!inDateRange(w.createTime, workFilter.dateRange)) return false
    if (kw && !`${w.workName} ${w.description ?? ''} ${w.userId}`.toLowerCase().includes(kw)) return false
    return true
  })
})

const filteredAudits = computed(() => {
  const kw = auditFilter.keyword.trim().toLowerCase()
  return audits.value.filter((a) => {
    if (auditFilter.action && a.action !== auditFilter.action) return false
    if (auditFilter.bizType && a.bizType !== auditFilter.bizType) return false
    if (!inDateRange(a.createTime, auditFilter.dateRange)) return false
    if (kw && !`${a.targetName} ${a.note ?? ''}`.toLowerCase().includes(kw)) return false
    return true
  })
})

function resetWorkFilter(): void {
  workFilter.status = ''
  workFilter.dateRange = null
  workFilter.keyword = ''
}
function resetAuditFilter(): void {
  auditFilter.action = ''
  auditFilter.bizType = ''
  auditFilter.dateRange = null
  auditFilter.keyword = ''
}

/** 审核弹窗状态 */
const reviewVisible = ref(false)
const reviewBusy = ref(false)
const reviewTarget = reactive<{ id: number; name: string }>({ id: 0, name: '' })
const reviewForm = reactive({ approve: true, note: '' })

function formatTime(value: string | null): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}
function statusLabel(s: string): string {
  return { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已拒绝' }[s] ?? s
}
function auditActionLabel(a: string): string {
  return a === 'APPROVE' ? '通过' : a === 'REJECT' ? '拒绝' : a
}

async function loadWorks(): Promise<void> {
  loading.works = true
  try {
    works.value = await listAllWorks()
  } catch (error) {
    ElMessage.error((error as Error).message || '作品列表加载失败')
  } finally {
    loading.works = false
  }
}
async function loadAudits(): Promise<void> {
  loading.audits = true
  try {
    audits.value = await listAudits()
  } catch (error) {
    ElMessage.error((error as Error).message || '审核日志加载失败')
  } finally {
    loading.audits = false
  }
}

function onTabChange(name: string): void {
  if (name === 'works') void loadWorks()
  if (name === 'audits') void loadAudits()
}

function openReview(id: number, name: string): void {
  reviewTarget.id = id
  reviewTarget.name = name
  reviewForm.approve = true
  reviewForm.note = ''
  reviewVisible.value = true
}

async function submitReview(): Promise<void> {
  const note = reviewForm.note.trim()
  if (!reviewForm.approve && !note) {
    ElMessage.warning('拒绝时必须填写审核意见')
    return
  }
  reviewBusy.value = true
  try {
    await reviewDesignerWork(reviewTarget.id, { approve: reviewForm.approve, note })
    ElMessage.success(reviewForm.approve ? '作品已审核上架' : '作品已拒绝')
    void loadWorks()
    reviewVisible.value = false
  } catch (error) {
    ElMessage.error((error as Error).message || '审核失败')
  } finally {
    reviewBusy.value = false
  }
}

/** 带 token 下载附件（下载接口有鉴权，普通 a 标签不带 token 会 401） */
async function downloadAttachment(row: DesignerSubmissionVo): Promise<void> {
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

onMounted(loadWorks)
</script>

<template>
  <div class="designer-audit">
    <el-tabs v-model="tab" @tab-change="onTabChange">
      <!-- 作品投稿 -->
      <el-tab-pane label="作品投稿" name="works">
        <div class="audit-panel" v-loading="loading.works">
          <div class="audit-bar">
            <span class="section-note">所有用户均可投稿；通过后作品上架，拒绝请写明原因（投稿人可见）。</span>
            <el-button size="small" @click="loadWorks">刷新</el-button>
          </div>
          <div class="audit-filters">
            <el-select v-model="workFilter.status" placeholder="全部状态" clearable style="width: 130px">
              <el-option label="待审核" value="PENDING" />
              <el-option label="已通过" value="APPROVED" />
              <el-option label="已拒绝" value="REJECTED" />
            </el-select>
            <el-date-picker
              v-model="workFilter.dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              :locale="zhCn"
              :shortcuts="dateShortcuts"
              style="width: 260px"
            />
            <el-input
              v-model="workFilter.keyword"
              placeholder="作品名 / 简介 / 投稿人ID"
              clearable
              style="width: 200px"
            />
            <el-button size="small" @click="resetWorkFilter">重置</el-button>
            <span class="filter-count">共 {{ filteredWorks.length }} / {{ works.length }} 条</span>
          </div>
          <el-table :data="filteredWorks" border stripe size="small" empty-text="暂无符合条件的投稿">
            <el-table-column label="作品名" min-width="180">
              <template #default="{ row }">
                <div class="work-cell">
                  <img v-if="row.posterUrl" class="poster-thumb" :src="row.posterUrl" :alt="row.workName + ' 海报'" />
                  <span>{{ row.workName }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="description" label="简介" min-width="200" show-overflow-tooltip />
            <el-table-column label="附件" min-width="150">
              <template #default="{ row }">
                <el-button v-if="row.fileUrl" link type="primary" size="small" @click="downloadAttachment(row)">
                  📎 {{ row.fileName }}
                </el-button>
                <span v-else class="reviewed">无</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">{{ statusLabel(row.status) }}</template>
            </el-table-column>
            <el-table-column label="投稿时间" min-width="150">
              <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column prop="reviewNote" label="审核意见" min-width="160" show-overflow-tooltip />
            <el-table-column label="操作" width="100" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.status === 'PENDING'" link type="primary" size="small" @click="openReview(row.id, row.workName)">
                  审核
                </el-button>
                <span v-else class="reviewed">已处理</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- 审核日志 -->
      <el-tab-pane label="审核日志" name="audits">
        <div class="audit-panel" v-loading="loading.audits">
          <div class="audit-bar">
            <span class="section-note">所有审核操作留痕，倒序展示。</span>
            <el-button size="small" @click="loadAudits">刷新</el-button>
          </div>
          <div class="audit-filters">
            <el-select v-model="auditFilter.bizType" placeholder="全部类型" clearable style="width: 130px">
              <el-option label="作品投稿" value="WORK" />
              <el-option label="身份申请(历史)" value="IDENTITY" />
            </el-select>
            <el-select v-model="auditFilter.action" placeholder="全部结论" clearable style="width: 130px">
              <el-option label="通过" value="APPROVE" />
              <el-option label="拒绝" value="REJECT" />
            </el-select>
            <el-date-picker
              v-model="auditFilter.dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              :locale="zhCn"
              :shortcuts="dateShortcuts"
              style="width: 260px"
            />
            <el-input
              v-model="auditFilter.keyword"
              placeholder="对象 / 审核意见"
              clearable
              style="width: 180px"
            />
            <el-button size="small" @click="resetAuditFilter">重置</el-button>
            <span class="filter-count">共 {{ filteredAudits.length }} / {{ audits.length }} 条</span>
          </div>
          <el-table :data="filteredAudits" border stripe size="small" empty-text="暂无符合条件的记录">
            <el-table-column label="类型" width="110">
              <template #default="{ row }">{{ row.bizType === 'IDENTITY' ? '身份申请' : '作品投稿' }}</template>
            </el-table-column>
            <el-table-column prop="targetName" label="对象" min-width="150" />
            <el-table-column label="结论" width="90">
              <template #default="{ row }">{{ auditActionLabel(row.action) }}</template>
            </el-table-column>
            <el-table-column prop="note" label="审核意见" min-width="240" show-overflow-tooltip />
            <el-table-column label="时间" min-width="160">
              <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog
      v-model="reviewVisible"
      :title="`审核作品投稿：${reviewTarget.name}`"
      width="min(480px, 92vw)"
      align-center
    >
      <el-form label-position="top">
        <el-form-item label="审核结论">
          <el-radio-group v-model="reviewForm.approve">
            <el-radio :value="true">通过</el-radio>
            <el-radio :value="false">拒绝</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="reviewForm.approve ? '审核意见（选填）' : '拒绝原因（必填）'">
          <el-input
            v-model="reviewForm.note"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            placeholder="填写意见；拒绝时投稿人可见"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reviewVisible = false">取消</el-button>
        <el-button type="primary" :loading="reviewBusy" @click="submitReview">确认审核</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.audit-panel {
  min-height: 120px;
}
.audit-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.section-note {
  color: var(--muted);
  font-size: 13px;
}
.audit-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}
.filter-count {
  margin-left: auto;
  color: var(--muted);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
.reviewed {
  color: var(--muted);
  font-size: 12px;
}
.work-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}
.poster-thumb {
  width: 34px;
  height: 34px;
  flex: none;
  object-fit: cover;
  border: 1px solid var(--line);
  border-radius: 4px;
}
</style>
