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

export type RootPhase = 'WAITING' | 'TURN' | 'FINISHED'
export type RootStep = 'DAWN' | 'DAY' | 'DUSK' | ''

export type RootPieceKind = 'WARRIOR' | 'BUILDING' | 'TOKEN' | 'RUIN'

export interface RootPiece {
  seatNo: number
  kind: RootPieceKind
  count: number
}

/** 一处清空地（部署区）的公开状态 */
export interface RootClearing {
  id: string
  name: string
  suit: 'MOUSE' | 'RABBIT' | 'FOX'
  slots: number
  rulerSeatNo: number
  pieces: RootPiece[]
}

/** 手牌；craftable 表示当前是否具备制作条件 */
export interface RootCard {
  key: string
  suit: 'BIRD' | 'RABBIT' | 'FOX' | 'MOUSE'
  name: string
  kind: 'CRAFT' | 'DOMINANCE'
  vp: number
  craftable: boolean
  imageKey: string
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
  deckCount: number
  dominance: RootDominance | null
  events: RootEvent[]
  rankings: RootRanking[]
}

/** 发给服务端的行动参数 */
export interface RootActionPayload {
  action: 'GATHER' | 'CRAFT' | 'BATTLE' | 'MOVE' | 'BUILD' | 'PLACE' | 'DOMINANCE'
  clearingId?: string
  targetClearingId?: string
  targetSeatNo?: number
  cardKey?: string
  count?: number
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
