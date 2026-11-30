import { rawRequest } from '@/utils/request'

/** 王权投铸 HTTP/WS 共享类型。后端快照的 gameState 为公共视角，self 才是本人手牌。 */
export interface ThroneSeat {
  seatNo: number
  name: string | null
  online: boolean
  afk: boolean
  heroId: string | null
}

export type ThroneStatus = 'WAITING' | 'PLAYING' | 'FINISHED' | 'CLOSED'

export interface ThroneRoomInfo {
  roomId: string
  hostName: string
  maxPlayers: number
  status: ThroneStatus
  seats: ThroneSeat[]
  mySeatNo: number | null
  afkPlayers: string[]
}

export interface ThroneRoomListItem {
  roomId: string
  hostName: string
  maxPlayers: number
  seatedCount: number
  status: ThroneStatus
}

export interface ThroneRoomListData {
  rooms: ThroneRoomListItem[]
  waitingCount: number
  playingCount: number
}

export interface ThroneRoomData {
  success: boolean
  room?: ThroneRoomInfo
  error?: string
}

/** 技能发动所需的骰面与数量；atLeast=true 表示「至少 N 个」，false 表示「恰好 N 个」。 */
export interface ThroneDiceNeed {
  faceName: string
  count: number
  atLeast: boolean
}

export interface ThroneSkillOption {
  id: string
  name: string
  description: string
  diceNeeds?: ThroneDiceNeed[]
  requirementText?: string
}

/** 技能预估中列出的相关指示物；optional 项可在释放前勾选是否生效。 */
export interface ThroneSkillPreviewToken {
  key: string
  type: string
  name: string
  description: string
  optional: boolean
  applied: boolean
  stacks: number
  detail: string
}

/** 释放技能前的预估（防御掷骰/附投骰用区间表示）。 */
export interface ThroneSkillPreview {
  skillId: string
  skillName: string
  damageMin: number
  damageMax: number
  heal: number
  tokens: ThroneSkillPreviewToken[]
  notes: string[]
}

/** 英雄专属骰面：value 是点数，name 是花色类型，icon/color 用于展示。 */
export interface ThroneDiceFace {
  value: number
  name: string
  icon?: string
  color?: string
}

/** 英雄专属状态指示物定义：悬浮展示效果说明，debuff 决定配色。 */
export interface ThroneTokenOption {
  type: string
  name: string
  description: string
  maxStacks: number
  debuff: boolean
}

export interface ThroneHeroOption {
  id: string
  name: string
  description: string
  skills: ThroneSkillOption[]
  /** 旧服务端可能不下发；前端按空数组兜底。 */
  diceFaces?: ThroneDiceFace[]
  /** 旧服务端可能不下发；前端按内置 token 元数据兜底。 */
  tokens?: ThroneTokenOption[]
}

/** 按花色聚合后的骰面信息。 */
export interface ThroneDiceFaceGroup {
  name: string
  values: number[]
  count: number
  icon?: string
  color?: string
}

export interface ThroneCard {
  id: string
  defId: string
  name: string
  type: 'ACTION' | 'UPGRADE'
  cpCost: number
  description: string
  upgradeTarget?: string | null
}

export interface ThroneToken {
  type: string
  stacks: number
}

export interface ThronePublicPlayer {
  id: string
  name: string
  heroId: string
  hp: number
  maxHp: number
  cp: number
  handSize: number
  deckSize: number
  discardSize: number
  tokens: ThroneToken[]
  upgrades: string[]
  disconnected: boolean
}

export interface ThronePrivatePlayer extends ThronePublicPlayer {
  hand: ThroneCard[]
}

export interface ThroneDiceRoll {
  values: number[]
  faces: string[]
  keptDice: boolean[]
  rerollsLeft: number
  maxRerolls: number
}

/** 超时托管：断线/AFK/长时间未操作时服务端代执行的一步。 */
export interface ThroneAutoAction {
  playerId: string
  action: 'ROLL' | 'SKILL' | 'ADVANCE'
  detail: string
}

export interface ThroneLogEntry {
  timestamp: number
  playerId: string
  playerName: string
  message: string
  type: string
}

export interface ThroneGameState {
  roomId: string
  phase: string
  currentPlayerId: string
  roundNumber: number
  players: Record<string, ThronePublicPlayer>
  turnOrder: string[]
  diceRoll: ThroneDiceRoll | null
  winnerId: string | null
  /** 并列胜者（同归于尽时可能有多个）；旧客户端只读 winnerId 也可工作。 */
  winnerIds: string[]
  log: ThroneLogEntry[]
}

export interface ThroneSnapshot {
  started: boolean
  gameState: ThroneGameState | null
  self: ThronePrivatePlayer | null
  heroes: ThroneHeroOption[]
}

export function listRooms(): Promise<ThroneRoomListData> {
  return rawRequest.get('/api/dice-throne/rooms')
}

export function createRoom(playerName: string, maxPlayers?: number): Promise<ThroneRoomData> {
  return rawRequest.post('/api/dice-throne/rooms', { playerName, maxPlayers })
}

export function takeSeat(roomId: string, playerName: string, seatNo?: number): Promise<ThroneRoomData> {
  return rawRequest.post(`/api/dice-throne/rooms/${roomId}/seat`, { playerName, seatNo })
}

export function standUp(roomId: string, playerName: string): Promise<ThroneRoomData> {
  return rawRequest.post(`/api/dice-throne/rooms/${roomId}/stand`, { playerName })
}

export function getRoom(roomId: string, playerName?: string): Promise<ThroneRoomData> {
  return rawRequest.get(`/api/dice-throne/rooms/${roomId}`, { params: { playerName } })
}
