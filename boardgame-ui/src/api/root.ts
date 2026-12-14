import { rawRequest } from '@/utils/request'

/** 派系码 */
export type RootFactionCode = 'MARQUISE' | 'EYRIE' | 'ALLIANCE' | 'VAGABOND'

/** 座位视图（后端 RootRoomVO.seats）：4 个派系座位固定输出，空座 name 为 null */
export interface RootSeat {
  seatNo: number
  factionCode: RootFactionCode
  factionName: string
  color: string
  name: string | null
  online: boolean
  afk: boolean
}

export type RootStatus = 'WAITING' | 'PLAYING' | 'FINISHED'

export type RootPhase = 'WAITING' | 'SETUP' | 'TURN' | 'FINISHED'
export type RootStep = 'DAWN' | 'DAY' | 'DUSK' | ''

export type RootPieceKind = 'WARRIOR' | 'BUILDING' | 'TOKEN' | 'RUIN'
export type RootBuildingType = 'KEEP' | 'RECRUITER' | 'WORKSHOP' | 'SAWMILL' | 'NEST' | 'BASE'

export interface RootPiece {
  seatNo: number
  kind: RootPieceKind
  count: number
  subtype?: RootBuildingType
}

/** 清空地统治分：只有士兵和建筑计入，标记与游侠棋子为 0 */
export interface RootRuleScore {
  seatNo: number
  score: number
}

/** 一处清空地（部署区）的公开状态 */
export interface RootClearing {
  id: string
  name: string
  suit: 'MOUSE' | 'RABBIT' | 'FOX'
  slots: number
  rulerSeatNo: number
  pieces: RootPiece[]
  /** 各派系统治分，用于说明平局为何无人统治 */
  ruleScores: RootRuleScore[]
  /** 建筑子类型 → 数量；KEEP 是标记，不计入 */
  buildingCounts: Record<string, number>
}

/** 手牌；craftable 表示当前是否具备制作条件 */
export interface RootCard {
  key: string
  suit: 'BIRD' | 'RABBIT' | 'FOX' | 'MOUSE'
  name: string
  kind: 'CRAFT' | 'DOMINANCE' | 'AMBUSH'
  vp: number
  craftable: boolean
  imageKey: string
  /** 制作所需同花色制作件数量；支配/伏击为 0 */
  craftCost: number
  /** 机器可读效果标签 */
  effect: string
}

export interface RootDominance {
  seatNo: number
  suit: string
  key: string
  active: boolean
}

export interface RootSnapshotPlayer {
  seatNo: number
  factionCode: RootFactionCode
  factionName: string
  color: string
  name: string
  online: boolean
  afk: boolean
  vp: number
  cards: number
  warriors: number
  buildings: number
  tokens: number
  scoreDetail: string
  leaderKey?: string
  vagabondKey?: string
  supporterCount?: number
  /** 按花色统计的可用制作件；BIRD 为万能件总数 */
  craftPieces?: Record<string, number>
}

export interface RootEvent {
  seq: number
  code: string
  message: string
  data: Record<string, any>
}

export interface RootRanking {
  seatNo: number
  name: string
  factionName: string
  vp: number
  rankNo: number
}

export type RootSetupStage =
  | 'CAT_KEEP' | 'CAT_BUILDINGS' | 'EYRIE_NEST' | 'CAT_WARRIORS'
  | 'EYRIE_LEADER' | 'ALLIANCE_SUPPORTERS' | 'VAGABOND_IDENTITY'
  | 'VAGABOND_PLACE' | 'DRAW_HANDS' | 'NONE'

export interface RootSetupOption {
  key: string
  label: string
  detail: string
}

/** SETUP 阶段：当前步骤、决策座位与合法选项 */
export interface RootSetup {
  stage: RootSetupStage
  actorSeatNo: number
  hint: string
  clearings: string[]
  buildings: RootBuildingType[]
  leaders: RootSetupOption[]
  vagabonds: RootSetupOption[]
}

/** STATE_SYNC 全量快照 */
export interface RootSnapshot {
  phase: RootPhase
  step: RootStep
  round: number
  currentSeatNo: number
  victoryTarget: number
  actionsLeft: number
  /** 黎明/夜晚已确认的座位；白天为空 */
  stepConfirms: number[]
  players: RootSnapshotPlayer[]
  clearings: RootClearing[]
  myHand: RootCard[]
  mySupporters?: RootCard[]
  deckCount: number
  dominance: RootDominance | null
  setup?: RootSetup | null
  events: RootEvent[]
  rankings: RootRanking[]
}

/** 行军棋子选择：WARRIOR / TOKEN / BUILDING，或 BUILDING:WORKSHOP 指定子类型 */
export type RootMovePieces = Record<string, number>

/** 发给服务端的行动参数 */
export interface RootActionPayload {
  action: 'GATHER' | 'CRAFT' | 'BATTLE' | 'MOVE' | 'BUILD' | 'PLACE' | 'DOMINANCE'
  clearingId?: string
  targetClearingId?: string
  targetSeatNo?: number
  cardKey?: string
  count?: number
  /** MOVE 专用：一次可移动任意棋子组合；不传则默认移动全部士兵 */
  pieces?: RootMovePieces
}

/** 发给服务端的开局布置选择 */
export interface RootSetupPayload {
  clearingId?: string
  buildingType?: RootBuildingType
  leaderKey?: string
  vagabondKey?: string
}

export interface RootRoomInfo {
  roomId: string
  hostName: string
  maxPlayers: number
  status: RootStatus
  seats: RootSeat[]
  mySeatNo: number | null
  afkPlayers: string[]
}

export interface RootRoomListItem {
  roomId: string
  hostName: string
  maxPlayers: number
  seatedCount: number
  status: RootStatus
}

export interface RootRoomListData {
  rooms: RootRoomListItem[]
  waitingCount: number
  playingCount: number
}

export interface RootRoomData {
  success: boolean
  room?: RootRoomInfo
  error?: string
}

export function listRooms(): Promise<RootRoomListData> {
  return rawRequest.get('/api/root/rooms')
}

/** 创建房间：maxPlayers 2-4，缺省 4；建房不自动入座 */
export function createRoom(playerName: string, maxPlayers?: number): Promise<RootRoomData> {
  return rawRequest.post('/api/root/rooms', { playerName, maxPlayers })
}

/** 选派系入座：faction 可选，缺省自动占第一个空派系 */
export function takeSeat(
  roomId: string,
  playerName: string,
  faction?: RootFactionCode,
): Promise<RootRoomData> {
  return rawRequest.post(`/api/root/rooms/${roomId}/seat`, { playerName, faction })
}

export function standUp(roomId: string, playerName: string): Promise<RootRoomData> {
  return rawRequest.post(`/api/root/rooms/${roomId}/stand`, { playerName })
}

export function getRoom(roomId: string, playerName?: string): Promise<RootRoomData> {
  return rawRequest.get(`/api/root/rooms/${roomId}`, { params: { playerName } })
}
