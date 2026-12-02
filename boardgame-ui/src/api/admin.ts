/**
 * 管理员后台数据层。
 *
 * 所有接口都在服务端按 superadmin 角色二次校验；前端只负责隐藏入口和展示，
 * 不能把角色判断当作安全边界。
 */
import { request } from '@/utils/request'

/** 近 7 日按天对局数 */
export interface AdminTrendPoint {
  day: string
  count: number
}

/** 平台总览 */
export interface AdminOverview {
  totalUsers: number
  totalMatches: number
  onlineCount: number
  playingRooms: number
  trend: AdminTrendPoint[]
}

/** 单款游戏的游玩数据与热度 */
export interface AdminGameStats {
  gameCode: string
  gameName: string
  zoneCode: string
  playable: number
  sortNo: number
  createTime: string | null
  totalMatches: number
  recentMatches: number
  avgMinutes: number | null
  players: number
  winRate: number | null
  activeRooms: number
  connectedRooms: number
  heat: number
}

/** 实时房间摘要 */
export interface AdminRoom {
  roomId: string
  gameCode: string
  hostName: string
  status: 'WAITING' | 'PLAYING' | 'FINISHED' | 'CLOSED' | string
  online: boolean
  createdAt: string | null
  lastActivityAt: string | null
}

/** 用户列表条目（SysUserVo 的管理员可见子集） */
export interface AdminUser {
  userId: number
  deptId: number | null
  userName: string
  nickName: string
  userType: string
  gender: string | null
  age: number | null
  favGameTypes: string | null
  email: string | null
  phoneNumber: string | null
  avatar: number | null
  status: string
  loginIp: string | null
  loginDate: string | null
  createTime: string | null
  roleIds?: number[] | null
  postIds?: number[] | null
  roles?: Array<{ roleId: number; roleName: string; roleKey: string }> | null
}

/** 管理员编辑用户入参：账号、部门、头像、密码不开放 */
export interface AdminUserEditBody {
  userId: number
  nickName: string
  email: string | null
  phoneNumber: string | null
  gender: string | null
  age: number | null
  favGameTypes: string | null
  status: string
  roleIds: number[]
}

/** 可分配的角色（后台专用，不依赖 system:role:list 菜单权限） */
export interface AdminRole {
  roleId: number
  roleName: string
  roleKey: string
}

/** 玩家搜索下拉项 */
export interface AdminPlayerOption {
  userId: number
  userName: string
  nickName: string
}

/** 指定玩家在单款游戏上的数据 */
export interface AdminPlayerGameStat {
  gameCode: string
  gameName: string
  matches: number
  wins: number
  winRate: number | null
  avgRank: number | null
  lastPlayAt: string | null
}

/** 指定玩家的单场对局 */
export interface AdminPlayerMatch {
  matchNo: string
  gameCode: string
  playerCount: number
  seatNo: number
  rankNo: number
  score: number
  win: boolean
  status: string
  startTime: string | null
  endTime: string | null
}

/** 指定玩家的数据总览 */
export interface AdminPlayerStats {
  userId: number
  userName: string
  nickName: string
  registerTime: string | null
  totalMatches: number
  wins: number
  winRate: number | null
  avgRank: number | null
  totalScore: number
  lastPlayAt: string | null
  games: AdminPlayerGameStat[]
  matches: AdminPlayerMatch[]
}

/** RuoYi 分页信封 */
export interface AdminPage<T> {
  total: number
  rows: T[]
}

/** 用户列表查询条件 */
export interface AdminUserQuery {
  pageNum: number
  pageSize: number
  userName?: string
  nickName?: string
  status?: string
}

export function getAdminOverview(): Promise<AdminOverview> {
  return request.get('/api/dicego/admin/overview')
}

export function getAdminGameStats(): Promise<AdminGameStats[]> {
  return request.get('/api/dicego/admin/games/stats')
}

export function getAdminRooms(): Promise<AdminRoom[]> {
  return request.get('/api/dicego/admin/rooms')
}

/** 走后台专用接口，绕过原生 list 按 create_by 过滤的数据权限（业务超管看不到注册用户） */
export function getAdminUserList(params: AdminUserQuery): Promise<AdminPage<AdminUser>> {
  return request.get('/api/dicego/admin/users', { params })
}

/** 管理员编辑用户（走后台专用接口，不依赖 system:user:edit 菜单权限） */
export function updateAdminUser(body: AdminUserEditBody): Promise<void> {
  return request.put('/api/dicego/admin/users', body)
}

/** 管理员删除用户（可批量） */
export function deleteAdminUsers(userIds: number[]): Promise<void> {
  return request.delete(`/api/dicego/admin/users/${userIds.join(',')}`)
}

/** 用户详情（含角色），编辑身份前补齐列表未返回的角色字段 */
export function getAdminUserDetail(userId: number): Promise<AdminUser> {
  return request.get(`/api/dicego/admin/users/${userId}`)
}

/** 后台可分配的角色列表 */
export function getAdminRoles(): Promise<AdminRole[]> {
  return request.get('/api/dicego/admin/roles')
}

/** 上线 / 下线游戏（只改 game_definition.playable） */
export function setAdminGamePlayable(gameCode: string, playable: 0 | 1): Promise<void> {
  return request.put(`/api/dicego/admin/games/${encodeURIComponent(gameCode)}/playable`, null, {
    params: { playable },
  })
}

/** 关闭指定游戏的全部房间，返回关闭数量 */
export function closeAdminGameRooms(gameCode: string): Promise<number> {
  return request.post(`/api/dicego/admin/games/${encodeURIComponent(gameCode)}/rooms/close`)
}

/** 关闭单个房间 */
export function closeAdminRoom(gameCode: string, roomId: string): Promise<void> {
  return request.post(
    `/api/dicego/admin/rooms/${encodeURIComponent(gameCode)}/${encodeURIComponent(roomId)}/close`,
  )
}

/** 搜索玩家（账号 / 昵称 / 用户ID） */
export function searchAdminPlayers(keyword: string): Promise<AdminPlayerOption[]> {
  return request.get('/api/dicego/admin/players/search', { params: { keyword } })
}

/** 指定玩家的游戏数据 */
export function getAdminPlayerStats(userId: number): Promise<AdminPlayerStats> {
  return request.get(`/api/dicego/admin/players/${userId}/stats`)
}
