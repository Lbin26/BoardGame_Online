<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import {
  closeAdminGameRooms,
  closeAdminRoom,
  deleteAdminUsers,
  getAdminGameStats,
  getAdminOverview,
  getAdminPlayerStats,
  getAdminRoles,
  getAdminUserDetail,
  getAdminRooms,
  getAdminUserList,
  searchAdminPlayers,
  setAdminGamePlayable,
  updateAdminUser,
  type AdminGameStats,
  type AdminOverview,
  type AdminPlayerOption,
  type AdminPlayerStats,
  type AdminRole,
  type AdminRoom,
  type AdminUser,
  type AdminUserEditBody,
  type AdminUserQuery,
} from '@/api/admin'
import { fetchPlatformNotices, publishSystemNotice, toSystemNotices, type SystemNotice } from '@/api/notice'
import { POSTER_GAME_KEYS, ZONES } from '@/constants/catalog'
import { gameCodeToKey } from '@/utils/newGames'
import { useUserStore } from '@/store/user'
import DesignerAuditPanel from './DesignerAuditPanel.vue'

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
const roles = ref<AdminRole[]>([])
const notices = ref<SystemNotice[]>([])
const writing = reactive({ title: '', content: '' })
const publishing = ref(false)

/** 游玩数据：选中玩家后展示其个人数据，不选中时保持全游戏汇总 */
const playerOptions = ref<AdminPlayerOption[]>([])
const selectedPlayerId = ref<number | null>(null)
const playerStats = ref<AdminPlayerStats | null>(null)
const playerLoading = ref(false)
const gameBusy = ref<Record<string, boolean>>({})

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

/** 分区码 → 中文名（复用大厅 ZONES 单一数据源，未登记回退原码） */
function zoneLabel(code: string): string {
  return ZONES.find((z) => z.key === code)?.name ?? code
}

/** game_code → 游戏中文名（房间表只有 gameCode，用游戏定义反查） */
function gameNameOf(code: string): string {
  return games.value.find((g) => g.gameCode === code)?.gameName ?? code
}

/** 分区下拉选项：从数据中出现过的 zoneCode 派生，按 ZONES 顺序排列 */
const gameZoneOptions = computed(() => {
  const codes = new Set(games.value.map((g) => g.zoneCode).filter(Boolean))
  return ZONES.filter((z) => codes.has(z.key)).map((z) => ({ key: z.key, label: z.name }))
})

// —— 游戏管理筛选（分区 + 名称关键字 + 在线状态）——
const gameZoneFilter = ref('')
const gameNameFilter = ref('')
const gamePlayableFilter = ref('')
const filteredGames = computed(() => {
  const kw = gameNameFilter.value.trim().toLowerCase()
  return games.value.filter((g) => {
    if (gameZoneFilter.value && g.zoneCode !== gameZoneFilter.value) return false
    if (gamePlayableFilter.value === '1' && g.playable !== 1) return false
    if (gamePlayableFilter.value === '0' && g.playable !== 0) return false
    if (kw && !`${g.gameName} ${g.gameCode}`.toLowerCase().includes(kw)) return false
    return true
  })
})

// —— 游玩数据筛选（分区 + 游戏关键字）——
const statZoneFilter = ref('')
const statGameFilter = ref('')
const filteredStatGames = computed(() => {
  const kw = statGameFilter.value.trim().toLowerCase()
  return games.value.filter((g) => {
    if (statZoneFilter.value && g.zoneCode !== statZoneFilter.value) return false
    if (kw && !`${g.gameName} ${g.gameCode}`.toLowerCase().includes(kw)) return false
    return true
  })
})

// —— 房间监控筛选（游戏 + 状态 + 房号/房主关键字）——
const roomGameFilter = ref('')
const roomStatusFilter = ref('')
const roomKeyword = ref('')
const roomGameOptions = computed(() =>
  [...new Set(rooms.value.map((r) => r.gameCode).filter(Boolean))].sort(),
)
const filteredRooms = computed(() => {
  const kw = roomKeyword.value.trim().toLowerCase()
  return rooms.value.filter((r) => {
    if (roomGameFilter.value && r.gameCode !== roomGameFilter.value) return false
    if (roomStatusFilter.value && r.status !== roomStatusFilter.value) return false
    if (kw && !`${r.roomId} ${r.gameCode} ${r.hostName}`.toLowerCase().includes(kw)) return false
    return true
  })
})

/** 房间状态下拉选项 */
const ROOM_STATUS_OPTIONS = [
  { key: 'WAITING', label: '等待中' },
  { key: 'PLAYING', label: '对局中' },
  { key: 'FINISHED', label: '已结束' },
  { key: 'CLOSED', label: '已关闭' },
]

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

async function loadRoles(): Promise<void> {
  try {
    roles.value = await getAdminRoles()
  } catch (error) {
    ElMessage.error(errorMessage(error))
  }
}

async function refreshAll(): Promise<void> {
  await Promise.all([loadOverview(), loadGames(), loadRooms(), loadUsers(), loadNotices(), loadRoles()])
}

/** 游戏海报：game_code → 前端 key → public/posters/{key}.webp */
function posterUrl(gameCode: string): string | null {
  const key = gameCodeToKey(gameCode)
  return POSTER_GAME_KEYS.has(key) ? `/posters/${key}.webp` : null
}

async function onPlayableChange(row: AdminGameStats, value: 0 | 1): Promise<void> {
  const next = value === 1
  try {
    await ElMessageBox.confirm(
      next ? `确认上线「${row.gameName}」？大厅将立即出现该游戏入口。` : `确认下线「${row.gameName}」？大厅入口将立即移除，已有房间不受影响。`,
      next ? '上线游戏' : '下线游戏',
      { type: 'warning', confirmButtonText: '确认', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  gameBusy.value[row.gameCode] = true
  try {
    await setAdminGamePlayable(row.gameCode, value)
    row.playable = value
    ElMessage.success(next ? '游戏已上线' : '游戏已下线')
    await loadGames()
  } catch (error) {
    ElMessage.error(errorMessage(error))
    await loadGames()
  } finally {
    gameBusy.value[row.gameCode] = false
  }
}

function handlePlayableSwitch(row: AdminGameStats, value: unknown): void {
  void onPlayableChange(row, value ? 1 : 0)
}

async function closeRoomsOfGame(row: AdminGameStats): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认关闭「${row.gameName}」当前全部 ${row.activeRooms} 个房间？房内玩家会被断开。`,
      '关闭房间',
      { type: 'warning', confirmButtonText: '关闭', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  gameBusy.value[row.gameCode] = true
  try {
    const closed = await closeAdminGameRooms(row.gameCode)
    ElMessage.success(`已关闭 ${closed} 个房间`)
    await Promise.all([loadGames(), loadRooms()])
  } catch (error) {
    ElMessage.error(errorMessage(error))
  } finally {
    gameBusy.value[row.gameCode] = false
  }
}

async function closeOneRoom(row: AdminRoom): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认关闭房间 ${row.roomId}？房内玩家会被断开。`,
      '关闭房间',
      { type: 'warning', confirmButtonText: '关闭', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await closeAdminRoom(row.gameCode, row.roomId)
    ElMessage.success('房间已关闭')
    await Promise.all([loadGames(), loadRooms()])
  } catch (error) {
    ElMessage.error(errorMessage(error))
  }
}

async function findPlayers(query: string): Promise<void> {
  const keyword = query.trim()
  if (!keyword) {
    playerOptions.value = []
    return
  }
  try {
    playerOptions.value = await searchAdminPlayers(keyword)
  } catch (error) {
    ElMessage.error(errorMessage(error))
  }
}

async function selectPlayer(userId: number | null): Promise<void> {
  selectedPlayerId.value = userId
  if (userId == null) {
    playerStats.value = null
    return
  }
  playerLoading.value = true
  try {
    playerStats.value = await getAdminPlayerStats(userId)
  } catch (error) {
    ElMessage.error(errorMessage(error))
    playerStats.value = null
  } finally {
    playerLoading.value = false
  }
}

function clearPlayer(): void {
  playerOptions.value = []
  void selectPlayer(null)
}

/** 后端时间是 ISO 或 yyyy-MM-dd HH:mm:ss，统一截成 MM-dd HH:mm */
function shortTime(value: string | null): string {
  if (!value) return '—'
  return value.replace('T', ' ').slice(5, 16)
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

async function openEdit(row: AdminUser): Promise<void> {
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
  // 列表接口不返回角色，打开编辑框时补拉详情，避免误把用户降级为无身份
  try {
    const detail = await getAdminUserDetail(row.userId)
    editForm.roleIds = detail.roleIds?.length
      ? [...detail.roleIds]
      : (detail.roles ?? []).map((role) => role.roleId)
  } catch (error) {
    ElMessage.error(errorMessage(error))
  }
}

async function submitEdit(): Promise<void> {
  if (!editForm.nickName.trim()) {
    ElMessage.warning('昵称不能为空')
    return
  }
  if (editForm.roleIds.length === 0) {
    ElMessage.warning('请至少选择一个身份')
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
          <div class="filter-bar">
            <el-select v-model="gameZoneFilter" class="filter-select" placeholder="全部分区" clearable>
              <el-option v-for="z in gameZoneOptions" :key="z.key" :label="z.label" :value="z.key" />
            </el-select>
            <el-select v-model="gamePlayableFilter" class="filter-sm" placeholder="全部状态" clearable>
              <el-option label="已上线" value="1" />
              <el-option label="未上线" value="0" />
            </el-select>
            <el-input v-model="gameNameFilter" placeholder="搜索游戏名称 / game_code" clearable />
            <span class="filter-count">{{ filteredGames.length }} / {{ games.length }}</span>
            <el-button
              v-if="gameZoneFilter || gamePlayableFilter || gameNameFilter"
              link
              size="small"
              @click="gameZoneFilter = ''; gamePlayableFilter = ''; gameNameFilter = ''"
            >清除筛选</el-button>
          </div>
          <el-table :data="filteredGames" border stripe empty-text="没有符合条件的游戏">
            <el-table-column label="海报" width="76">
              <template #default="{ row }">
                <img
                  v-if="posterUrl(row.gameCode)"
                  class="game-poster"
                  :src="posterUrl(row.gameCode)!"
                  :alt="`${row.gameName} 海报`"
                />
                <span v-else class="poster-none">无海报</span>
              </template>
            </el-table-column>
            <el-table-column prop="gameCode" label="game_code" min-width="150" />
            <el-table-column prop="gameName" label="名称" min-width="130" />
            <el-table-column label="分区" min-width="120">
              <template #default="{ row }">{{ zoneLabel(row.zoneCode) }}</template>
            </el-table-column>
            <el-table-column label="上线" width="100">
              <template #default="{ row }">
                <el-switch
                  :model-value="row.playable === 1"
                  :loading="!!gameBusy[row.gameCode]"
                  active-text="开"
                  inactive-text="关"
                  @change="handlePlayableSwitch(row, $event)"
                />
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
            <el-table-column label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <el-button
                  link
                  type="danger"
                  size="small"
                  :disabled="row.activeRooms === 0 || !!gameBusy[row.gameCode]"
                  @click="closeRoomsOfGame(row)"
                >
                  关闭房间
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <el-tab-pane label="游玩数据" name="stats">
        <div v-loading="loading.games || playerLoading" class="admin-panel">
          <div class="section-note">统计口径：game_match 与 game_match_player，已排除逻辑删除的对局</div>

          <section class="admin-card player-lookup">
            <div class="lookup-head">
              <h2>指定玩家</h2>
              <el-button v-if="selectedPlayerId != null" link type="primary" size="small" @click="clearPlayer">
                返回全游戏统计
              </el-button>
            </div>
            <div class="filter-bar">
              <el-select
                v-model="selectedPlayerId"
                filterable
                remote
                clearable
                reserve-keyword
                placeholder="输入账号 / 昵称 / 用户ID 搜索玩家"
                :remote-method="findPlayers"
                :loading="playerLoading"
                style="width: 320px"
                @change="selectPlayer"
              >
                <el-option
                  v-for="player in playerOptions"
                  :key="player.userId"
                  :label="`${player.nickName}（${player.userName}）`"
                  :value="player.userId"
                />
              </el-select>
            </div>

            <template v-if="playerStats">
              <div class="player-metrics">
                <div class="metric-card">
                  <span class="metric-label">累计对局</span>
                  <strong class="metric-value">{{ playerStats.totalMatches }}</strong>
                </div>
                <div class="metric-card">
                  <span class="metric-label">获胜场次</span>
                  <strong class="metric-value">{{ playerStats.wins }}</strong>
                </div>
                <div class="metric-card">
                  <span class="metric-label">胜率</span>
                  <strong class="metric-value">{{ playerStats.winRate ?? '—' }}{{ playerStats.winRate == null ? '' : '%' }}</strong>
                </div>
                <div class="metric-card">
                  <span class="metric-label">平均名次</span>
                  <strong class="metric-value">{{ playerStats.avgRank ?? '—' }}</strong>
                </div>
                <div class="metric-card">
                  <span class="metric-label">累计得分</span>
                  <strong class="metric-value">{{ playerStats.totalScore }}</strong>
                </div>
              </div>
              <p class="card-sub">
                {{ playerStats.nickName }}（{{ playerStats.userName }}）· 注册于 {{ shortTime(playerStats.registerTime) }} · 最近对局 {{ shortTime(playerStats.lastPlayAt) }}
              </p>

              <h3 class="sub-title">分游戏数据</h3>
              <el-table :data="playerStats.games" border stripe size="small" empty-text="暂无参与记录">
                <el-table-column prop="gameName" label="游戏" min-width="150" />
                <el-table-column prop="matches" label="场次" width="90" />
                <el-table-column prop="wins" label="胜场" width="90" />
                <el-table-column label="胜率" width="100">
                  <template #default="{ row }">{{ row.winRate == null ? '—' : `${row.winRate}%` }}</template>
                </el-table-column>
                <el-table-column label="平均名次" width="100">
                  <template #default="{ row }">{{ row.avgRank ?? '—' }}</template>
                </el-table-column>
                <el-table-column label="最近对局" min-width="130">
                  <template #default="{ row }">{{ shortTime(row.lastPlayAt) }}</template>
                </el-table-column>
              </el-table>

              <h3 class="sub-title">最近 20 场对局</h3>
              <el-table :data="playerStats.matches" border stripe size="small" empty-text="暂无对局明细">
                <el-table-column prop="matchNo" label="对局编号" min-width="160" />
                <el-table-column prop="gameCode" label="游戏" min-width="140" />
                <el-table-column label="结果" width="100">
                  <template #default="{ row }">
                    <el-tag :type="row.win ? 'success' : 'info'" size="small">
                      {{ row.status !== '2' ? '进行中' : (row.win ? '胜' : `第 ${row.rankNo} 名`) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="playerCount" label="人数" width="80" />
                <el-table-column prop="score" label="得分" width="90" />
                <el-table-column label="开始时间" min-width="140">
                  <template #default="{ row }">{{ shortTime(row.startTime) }}</template>
                </el-table-column>
              </el-table>
            </template>
          </section>

          <h3 class="sub-title">全游戏汇总</h3>
          <div class="filter-bar">
            <el-select v-model="statZoneFilter" class="filter-select" placeholder="全部分区" clearable>
              <el-option v-for="z in gameZoneOptions" :key="z.key" :label="z.label" :value="z.key" />
            </el-select>
            <el-input v-model="statGameFilter" placeholder="搜索游戏名称 / game_code" clearable />
            <span class="filter-count">{{ filteredStatGames.length }} / {{ games.length }}</span>
            <el-button
              v-if="statZoneFilter || statGameFilter"
              link
              size="small"
              @click="statZoneFilter = ''; statGameFilter = ''"
            >清除筛选</el-button>
          </div>
          <el-table :data="filteredStatGames" border stripe empty-text="没有符合条件的游戏">
            <el-table-column prop="gameName" label="游戏" min-width="130" />
            <el-table-column label="分区" min-width="120">
              <template #default="{ row }">{{ zoneLabel(row.zoneCode) }}</template>
            </el-table-column>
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
          <div class="section-note">房间为内存对象，服务重启后清空；管理员可强制关闭房间（会断开房内玩家）</div>
          <div class="filter-bar">
            <el-select v-model="roomGameFilter" class="filter-select" placeholder="全部游戏" clearable>
              <el-option v-for="code in roomGameOptions" :key="code" :label="code" :value="code" />
            </el-select>
            <el-select v-model="roomStatusFilter" class="filter-sm" placeholder="全部状态" clearable>
              <el-option v-for="s in ROOM_STATUS_OPTIONS" :key="s.key" :label="s.label" :value="s.key" />
            </el-select>
            <el-input v-model="roomKeyword" placeholder="搜索房间号 / 房主" clearable />
            <span class="filter-count">{{ filteredRooms.length }} / {{ rooms.length }}</span>
            <el-button
              v-if="roomGameFilter || roomStatusFilter || roomKeyword"
              link
              size="small"
              @click="roomGameFilter = ''; roomStatusFilter = ''; roomKeyword = ''"
            >清除筛选</el-button>
          </div>
          <el-table :data="filteredRooms" border stripe empty-text="没有符合条件的房间">
            <el-table-column prop="roomId" label="房间号" width="110" />
            <el-table-column label="游戏" min-width="150">
              <template #default="{ row }">{{ gameNameOf(row.gameCode) }}</template>
            </el-table-column>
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
            <el-table-column label="操作" width="100" fixed="right">
              <template #default="{ row }">
                <el-button link type="danger" size="small" @click="closeOneRoom(row)">关闭</el-button>
              </template>
            </el-table-column>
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

      <el-tab-pane label="设计者审核" name="designerAudit">
        <DesignerAuditPanel />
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
        <el-form-item label="身份">
          <el-select v-model="editForm.roleIds" multiple style="width: 100%" placeholder="请选择身份">
            <el-option
              v-for="role in roles"
              :key="role.roleId"
              :label="role.roleName"
              :value="role.roleId"
            />
          </el-select>
          <div class="field-hint">可多选；修改超级管理员身份会同时改变后台访问权限</div>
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
.filter-bar .filter-select {
  width: 160px;
}
.filter-bar .filter-sm {
  width: 130px;
}
.filter-count {
  color: var(--muted);
  font-size: 12px;
  align-self: center;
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

.game-poster {
  display: block;
  width: 44px;
  height: 56px;
  object-fit: cover;
  border-radius: 4px;
  border: 1px solid var(--line);
}

.poster-none {
  color: var(--muted);
  font-size: 11px;
}

.sub-title {
  margin: 18px 0 10px;
  font-size: 15px;
  font-weight: 600;
}

.lookup-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.player-metrics {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 12px;
}

.player-metrics .metric-value {
  font-size: 24px;
}

.field-hint {
  margin-top: 4px;
  color: var(--muted);
  font-size: 12px;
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

  .player-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
