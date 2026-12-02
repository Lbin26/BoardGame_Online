<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import {
  deleteAdminUsers,
  getAdminGameStats,
  getAdminOverview,
  getAdminRooms,
  getAdminUserList,
  updateAdminUser,
  type AdminGameStats,
  type AdminOverview,
  type AdminRoom,
  type AdminUser,
  type AdminUserEditBody,
  type AdminUserQuery,
} from '@/api/admin'
import { fetchPlatformNotices, publishSystemNotice, toSystemNotices, type SystemNotice } from '@/api/notice'
import { useUserStore } from '@/store/user'

const router = useRouter()
const userStore = useUserStore()

const activeTab = ref('overview')
const loading = reactive({
  overview: false,
  games: false,
  rooms: false,
  users: false,
  notices: false,
})
const overview = ref<AdminOverview | null>(null)
const games = ref<AdminGameStats[]>([])
const rooms = ref<AdminRoom[]>([])
const users = ref<AdminUser[]>([])
const userTotal = ref(0)
const notices = ref<SystemNotice[]>([])
const writing = reactive({ title: '', content: '' })
const publishing = ref(false)

const userQuery = reactive<AdminUserQuery>({
  pageNum: 1,
  pageSize: 10,
  userName: '',
  nickName: '',
  status: '',
})

const editVisible = ref(false)
const editAccount = ref('')
const saving = ref(false)
const editForm = reactive<AdminUserEditBody>({
  userId: 0,
  nickName: '',
  email: null,
  phoneNumber: null,
  gender: '2',
  age: null,
  favGameTypes: null,
  status: '0',
  roleIds: [],
})

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

/** 后端只返回有对局的日期，这里补齐最近 7 天的零点 */
const trendPoints = computed(() => {
  const counts = new Map((overview.value?.trend ?? []).map((point) => [point.day, point.count]))
  const today = new Date()
  return Array.from({ length: 7 }, (_, index) => {
    const day = new Date(today)
    day.setDate(today.getDate() - (6 - index))
    const label = `${pad(day.getMonth() + 1)}-${pad(day.getDate())}`
    return { day: label, count: counts.get(label) ?? 0 }
  })
})

const maxTrend = computed(() => Math.max(1, ...trendPoints.value.map((point) => point.count)))
const heatGames = computed(() => [...games.value].sort((a, b) => b.heat - a.heat).slice(0, 7))
const onlineGames = computed(() => games.value.filter((game) => game.playable === 1))
const offlineGames = computed(() => games.value.filter((game) => game.playable === 0))

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : '请求失败'
}

async function loadOverview(): Promise<void> {
  loading.overview = true
  try {
    overview.value = await getAdminOverview()
  } catch (error) {
    ElMessage.error(errorMessage(error))
  } finally {
    loading.overview = false
  }
}

async function loadGames(): Promise<void> {
  loading.games = true
  try {
    games.value = await getAdminGameStats()
  } catch (error) {
    ElMessage.error(errorMessage(error))
  } finally {
    loading.games = false
  }
}

async function loadRooms(): Promise<void> {
  loading.rooms = true
  try {
    rooms.value = await getAdminRooms()
  } catch (error) {
    ElMessage.error(errorMessage(error))
  } finally {
    loading.rooms = false
  }
}

async function loadUsers(): Promise<void> {
  loading.users = true
  try {
    const page = await getAdminUserList(userQuery)
    users.value = page.rows ?? []
    userTotal.value = page.total ?? 0
  } catch (error) {
    ElMessage.error(errorMessage(error))
  } finally {
    loading.users = false
  }
}

async function loadNotices(): Promise<void> {
  loading.notices = true
  try {
    notices.value = toSystemNotices(await fetchPlatformNotices()).slice(0, 20)
  } catch (error) {
    ElMessage.error(errorMessage(error))
  } finally {
    loading.notices = false
  }
}

async function refreshAll(): Promise<void> {
  await Promise.all([loadOverview(), loadGames(), loadRooms(), loadUsers(), loadNotices()])
}

function onTabChange(name: string): void {
  if (name === 'overview') void loadOverview()
  if (name === 'games') void loadGames()
  if (name === 'rooms') void loadRooms()
  if (name === 'users') void loadUsers()
  if (name === 'notices') void loadNotices()
}

function searchUsers(): void {
  userQuery.pageNum = 1
  void loadUsers()
}

function resetUsers(): void {
  userQuery.userName = ''
  userQuery.nickName = ''
  userQuery.status = ''
  searchUsers()
}

function openEdit(row: AdminUser): void {
  editAccount.value = row.userName
  editForm.userId = row.userId
  editForm.nickName = row.nickName
  editForm.email = row.email || null
  editForm.phoneNumber = row.phoneNumber || null
  editForm.gender = row.gender || '2'
  editForm.age = row.age ?? null
  editForm.favGameTypes = row.favGameTypes || null
  editForm.status = row.status
  editForm.roleIds = row.roleIds?.length ? [...row.roleIds] : []
  editVisible.value = true
}

async function submitEdit(): Promise<void> {
  if (!editForm.nickName.trim()) {
    ElMessage.warning('昵称不能为空')
    return
  }
  saving.value = true
  try {
    await updateAdminUser({ ...editForm, nickName: editForm.nickName.trim() })
    editVisible.value = false
    ElMessage.success('用户信息已更新')
    await loadUsers()
  } catch (error) {
    ElMessage.error(errorMessage(error))
  } finally {
    saving.value = false
  }
}

async function removeUser(row: AdminUser): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确定删除用户「${row.nickName}」（${row.userName}）吗？该操作不可恢复。`,
      '删除用户',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await deleteAdminUsers([row.userId])
    ElMessage.success('用户已删除')
    await loadUsers()
  } catch (error) {
    ElMessage.error(errorMessage(error))
  }
}

async function publish(): Promise<void> {
  const title = writing.title.trim()
  const content = writing.content.trim()
  if (!title || !content) {
    ElMessage.warning('标题和内容不能为空')
    return
  }
  publishing.value = true
  try {
    await publishSystemNotice(title, content)
    writing.title = ''
    writing.content = ''
    ElMessage.success('公告已发布')
    await loadNotices()
  } catch (error) {
    ElMessage.error(errorMessage(error))
  } finally {
    publishing.value = false
  }
}

function roleNames(row: AdminUser): string {
  return row.roles?.map((item) => item.roleName).join('、') || '—'
}

function statusLabel(status: string): string {
  const map: Record<string, string> = {
    '0': '正常',
    '1': '停用',
    WAITING: '等待中',
    PLAYING: '对局中',
    FINISHED: '已结束',
    CLOSED: '已关闭',
  }
  return map[status] ?? status
}

function statusTagType(status: string): 'success' | 'warning' | 'info' | 'danger' {
  if (status === '0' || status === 'PLAYING') return 'success'
  if (status === 'WAITING' || status === '1') return 'warning'
  if (status === 'FINISHED') return 'info'
  return 'danger'
}

onMounted(() => {
  if (!userStore.userInfo) {
    void userStore.fetchProfile().catch(() => router.push('/login'))
  }
  void refreshAll()
})
</script>

<template>
  <div class="admin-page">
    <header class="admin-head">
      <div>
        <h1>管理员控制台</h1>
        <p>平台运营总览 · 用户、游戏、游玩数据与实时房间</p>
      </div>
      <div class="admin-head-actions">
        <el-button :loading="loading.overview" @click="refreshAll">刷新数据</el-button>
        <el-button @click="router.push('/lobby')">返回大厅</el-button>
      </div>
    </header>

    <el-tabs v-model="activeTab" class="admin-tabs" @tab-change="onTabChange">
      <el-tab-pane label="总览" name="overview">
        <div v-loading="loading.overview" class="admin-panel">
          <div class="metric-grid">
            <div class="metric-card">
              <span class="metric-label">注册用户</span>
              <strong class="metric-value">{{ overview?.totalUsers ?? '—' }}</strong>
            </div>
            <div class="metric-card">
              <span class="metric-label">累计对局</span>
              <strong class="metric-value">{{ overview?.totalMatches ?? '—' }}</strong>
            </div>
            <div class="metric-card">
              <span class="metric-label">当前在线</span>
              <strong class="metric-value">{{ overview?.onlineCount ?? '—' }}</strong>
            </div>
            <div class="metric-card">
              <span class="metric-label">进行中房间</span>
              <strong class="metric-value">{{ overview?.playingRooms ?? '—' }}</strong>
            </div>
          </div>

          <div class="admin-columns">
            <section class="admin-card">
              <h2>近 7 日对局趋势</h2>
              <p class="card-sub">按 game_match.start_time 聚合，单位：局</p>
              <div class="trend-chart">
                <div v-for="point in trendPoints" :key="point.day" class="trend-col">
                  <span class="trend-num">{{ point.count }}</span>
                  <div
                    class="trend-bar"
                    :style="{ height: `${Math.max(4, Math.round((point.count / maxTrend) * 130))}px` }"
                  ></div>
                  <span class="trend-day">{{ point.day }}</span>
                </div>
              </div>
            </section>

            <section class="admin-card">
              <h2>游戏热度排行</h2>
              <p class="card-sub">近 7 日场次 60% + 活跃房间 30% + 在线房间 10%</p>
              <div v-if="heatGames.length" class="heat-list">
                <div v-for="game in heatGames" :key="game.gameCode" class="heat-item">
                  <div class="heat-line">
                    <span>{{ game.gameName }}</span>
                    <span class="heat-num">{{ game.heat }}</span>
                  </div>
                  <div class="heat-track">
                    <div class="heat-fill" :style="{ width: `${game.heat}%` }"></div>
                  </div>
                </div>
              </div>
              <el-empty v-else description="暂无游戏定义" :image-size="60" />
            </section>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="用户管理" name="users">
        <div v-loading="loading.users" class="admin-panel">
          <div class="filter-bar">
            <el-input v-model="userQuery.userName" placeholder="登录账号" clearable @keyup.enter="searchUsers" />
            <el-input v-model="userQuery.nickName" placeholder="昵称" clearable @keyup.enter="searchUsers" />
            <el-select v-model="userQuery.status" placeholder="状态" clearable style="width: 120px">
              <el-option label="正常" value="0" />
              <el-option label="停用" value="1" />
            </el-select>
            <el-button type="primary" @click="searchUsers">搜索</el-button>
            <el-button @click="resetUsers">重置</el-button>
          </div>
          <el-table :data="users" border stripe empty-text="没有匹配的用户">
            <el-table-column prop="userId" label="ID" width="140" />
            <el-table-column prop="userName" label="账号" min-width="120" />
            <el-table-column prop="nickName" label="昵称" min-width="140" />
            <el-table-column label="角色" min-width="120">
              <template #default="{ row }">
                {{ roleNames(row) }}
              </template>
            </el-table-column>
            <el-table-column prop="email" label="邮箱" min-width="160">
              <template #default="{ row }">{{ row.email || '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="statusTagType(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="loginIp" label="最近登录 IP" min-width="130">
              <template #default="{ row }">{{ row.loginIp || '—' }}</template>
            </el-table-column>
            <el-table-column prop="loginDate" label="最近登录" min-width="160">
              <template #default="{ row }">{{ row.loginDate || '—' }}</template>
            </el-table-column>
            <el-table-column prop="createTime" label="注册时间" min-width="160" />
            <el-table-column label="操作" width="140" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
                <el-button link type="danger" size="small" @click="removeUser(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="pager">
            <el-pagination
              v-model:current-page="userQuery.pageNum"
              v-model:page-size="userQuery.pageSize"
              :total="userTotal"
              :page-sizes="[10, 20, 50]"
              layout="total, sizes, prev, pager, next"
              background
              @current-change="loadUsers"
              @size-change="searchUsers"
            />
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="游戏管理" name="games">
        <div v-loading="loading.games" class="admin-panel">
          <div class="section-note">
            已上线 {{ onlineGames.length }} 款 · 未上线 {{ offlineGames.length }} 款 · 数据源 game_definition
          </div>
          <el-table :data="games" border stripe empty-text="暂无游戏定义">
            <el-table-column prop="gameCode" label="game_code" min-width="150" />
            <el-table-column prop="gameName" label="名称" min-width="130" />
            <el-table-column prop="zoneCode" label="分区" min-width="110" />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="row.playable === 1 ? 'success' : 'info'" size="small">
                  {{ row.playable === 1 ? '已上线' : '未上线' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="createTime" label="上线时间" min-width="160" />
            <el-table-column prop="activeRooms" label="当前房间" width="100" />
            <el-table-column prop="heat" label="热度" width="90">
              <template #default="{ row }">
                <span class="heat-cell" :style="{ color: row.heat >= 60 ? 'var(--ok)' : 'var(--muted)' }">
                  {{ row.heat }}
                </span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <el-tab-pane label="游玩数据" name="stats">
        <div v-loading="loading.games" class="admin-panel">
          <div class="section-note">统计口径：game_match 与 game_match_player，已排除逻辑删除的对局</div>
          <el-table :data="games" border stripe empty-text="暂无对局数据">
            <el-table-column prop="gameName" label="游戏" min-width="130" />
            <el-table-column prop="totalMatches" label="累计场次" min-width="110" />
            <el-table-column prop="recentMatches" label="近 7 日" min-width="100" />
            <el-table-column prop="players" label="参与人数" min-width="110" />
            <el-table-column label="平均时长" min-width="110">
              <template #default="{ row }">
                {{ row.avgMinutes == null ? '—' : `${row.avgMinutes} 分钟` }}
              </template>
            </el-table-column>
            <el-table-column label="胜率" min-width="100">
              <template #default="{ row }">
                {{ row.winRate == null ? '—' : `${row.winRate}%` }}
              </template>
            </el-table-column>
            <el-table-column prop="connectedRooms" label="在线房间" min-width="110" />
            <el-table-column prop="heat" label="热度" width="90" />
          </el-table>
        </div>
      </el-tab-pane>

      <el-tab-pane label="房间监控" name="rooms">
        <div v-loading="loading.rooms" class="admin-panel">
          <div class="section-note">房间为内存对象，服务重启后清空；此处只读，不做强制关房</div>
          <el-table :data="rooms" border stripe empty-text="当前没有房间">
            <el-table-column prop="roomId" label="房间号" width="110" />
            <el-table-column prop="gameCode" label="游戏" min-width="150" />
            <el-table-column prop="hostName" label="房主" min-width="130" />
            <el-table-column label="状态" width="110">
              <template #default="{ row }">
                <el-tag :type="statusTagType(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="在线" width="80">
              <template #default="{ row }">{{ row.online ? '是' : '否' }}</template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" min-width="170" />
            <el-table-column prop="lastActivityAt" label="最后活动" min-width="170" />
          </el-table>
        </div>
      </el-tab-pane>

      <el-tab-pane label="公告与反馈" name="notices">
        <div class="admin-panel">
          <section class="admin-card">
            <h2>发布系统公告</h2>
            <p class="card-sub">发布后广播给全体在线用户，并写入平台消息中心</p>
            <el-form label-position="top" class="notice-form">
              <el-form-item label="标题">
                <el-input v-model="writing.title" maxlength="50" placeholder="例如：版本更新说明" />
              </el-form-item>
              <el-form-item label="内容">
                <el-input
                  v-model="writing.content"
                  type="textarea"
                  :rows="4"
                  maxlength="1000"
                  placeholder="公告正文"
                />
              </el-form-item>
              <el-button type="primary" :loading="publishing" @click="publish">发布公告</el-button>
            </el-form>
          </section>

          <section v-loading="loading.notices" class="admin-card">
            <h2>最近公告</h2>
            <div class="notice-list">
              <div v-for="notice in notices" :key="notice.id" class="notice-item">
                <div class="notice-title">{{ notice.title }}</div>
                <div class="notice-content">{{ notice.content }}</div>
                <div class="notice-time">{{ notice.createdAt }}</div>
              </div>
              <el-empty v-if="!notices.length" description="暂无公告" :image-size="60" />
            </div>
          </section>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="editVisible" title="编辑用户" width="520px" destroy-on-close>
      <el-form :model="editForm" label-width="86px">
        <el-form-item label="登录账号">
          <el-input :model-value="editAccount" disabled />
        </el-form-item>
        <el-form-item label="昵称">
          <el-input v-model="editForm.nickName" maxlength="30" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="editForm.status" style="width: 100%">
            <el-option label="正常" value="0" />
            <el-option label="停用" value="1" />
          </el-select>
        </el-form-item>
        <el-form-item label="性别">
          <el-select v-model="editForm.gender" style="width: 100%">
            <el-option label="男" value="0" />
            <el-option label="女" value="1" />
            <el-option label="未知" value="2" />
          </el-select>
        </el-form-item>
        <el-form-item label="年龄">
          <el-input-number v-model="editForm.age" :min="1" :max="150" controls-position="right" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="editForm.email" placeholder="选填" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="editForm.phoneNumber" placeholder="选填" />
        </el-form-item>
        <el-form-item label="偏好分区">
          <el-input v-model="editForm.favGameTypes" placeholder="逗号分隔，如 party,family" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitEdit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-page {
  max-width: 1400px;
  margin: 0 auto;
  padding: 28px 24px 60px;
  color: var(--ink);
}

.admin-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}

.admin-head h1 {
  margin: 0;
  font-size: 24px;
  font-weight: 600;
}

.admin-head p {
  margin: 6px 0 0;
  color: var(--muted);
  font-size: 13px;
}

.admin-head-actions {
  display: flex;
  gap: 10px;
}

.admin-tabs :deep(.el-tabs__item) {
  color: var(--muted);
}

.admin-tabs :deep(.el-tabs__item.is-active) {
  color: var(--color-primary);
}

.admin-panel {
  padding-top: 8px;
  min-height: 420px;
}

.metric-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 18px;
}

.metric-card {
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: var(--radius);
  padding: 18px 20px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.metric-label {
  color: var(--muted);
  font-size: 13px;
}

.metric-value {
  font-size: 30px;
  font-weight: 600;
  color: var(--color-primary);
}

.admin-columns {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(0, 1fr);
  gap: 14px;
}

.admin-card {
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: var(--radius);
  padding: 18px 20px;
  margin-bottom: 14px;
}

.admin-card h2 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}

.card-sub {
  margin: 6px 0 16px;
  color: var(--muted);
  font-size: 12px;
}

.trend-chart {
  display: flex;
  align-items: flex-end;
  gap: 12px;
  height: 190px;
  padding-top: 10px;
}

.trend-col {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
  height: 100%;
}

.trend-num {
  font-size: 12px;
  color: var(--muted);
}

.trend-bar {
  width: 100%;
  max-width: 54px;
  background: var(--color-primary);
  border-radius: 4px 4px 0 0;
}

.trend-day {
  font-size: 12px;
  color: var(--muted);
}

.heat-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.heat-line {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  margin-bottom: 6px;
}

.heat-num {
  color: var(--color-primary);
  font-weight: 600;
}

.heat-track {
  height: 7px;
  border-radius: 4px;
  background: var(--surface-2, rgba(128, 128, 128, 0.2));
  overflow: hidden;
}

.heat-fill {
  height: 100%;
  background: var(--ok, var(--color-primary));
  border-radius: 4px;
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 14px;
}

.filter-bar .el-input {
  width: 180px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.section-note {
  color: var(--muted);
  font-size: 13px;
  margin-bottom: 12px;
}

.heat-cell {
  font-weight: 600;
}

.notice-form {
  max-width: 620px;
  margin-top: 6px;
}

.notice-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.notice-item {
  border: 1px solid var(--line);
  border-radius: var(--radius);
  padding: 10px 14px;
}

.notice-title {
  font-weight: 600;
  font-size: 14px;
}

.notice-content {
  color: var(--muted);
  font-size: 13px;
  margin-top: 6px;
  white-space: pre-wrap;
}

.notice-time {
  color: var(--muted);
  font-size: 12px;
  margin-top: 6px;
}

@media (max-width: 1000px) {
  .metric-grid,
  .admin-columns {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
