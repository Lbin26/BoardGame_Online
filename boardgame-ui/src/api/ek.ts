import { rawRequest } from '@/utils/request'

export interface EkSeat {
  seatNo: number
  name: string | null
  online: boolean
  afk: boolean
}

export type EkStatus = 'WAITING' | 'PLAYING' | 'FINISHED' | 'CLOSED'
export type EkPhase = 'PLAY' | 'RESOLVE_EXPLODE' | 'FINISHED'
/** 牌型：爆炸猫/拆弹猫/跳过/攻击/预见未来/洗牌/野猫/普通猫 */
export type EkCardType =
  | 'EXPLODING_KITTEN' | 'DEFUSE' | 'SKIP' | 'ATTACK'
  | 'SEE_FUTURE' | 'SHUFFLE' | 'FERAL_CAT' | 'CAT'

export interface EkRoomInfo {
  roomId: string
  hostName: string
  maxPlayers: number
  status: EkStatus
  seats: EkSeat[]
  mySeatNo: number | null
  afkPlayers: string[]
}

export interface EkRoomListItem {
  roomId: string
  hostName: string
  maxPlayers: number
  seatedCount: number
  status: EkStatus
}

export interface EkRoomListData {
  rooms: EkRoomListItem[]
  waitingCount: number
  playingCount: number
}

export interface EkRoomData {
  success: boolean
  room?: EkRoomInfo
  error?: string
}

export interface EkCard {
  cardId: string
  type: EkCardType
  catKind: string
}

/** 按收件人个性化快照：players[].hand 只有本人非 null，其他人只给 cardCount。 */
export interface EkPlayer {
  seatNo: number
  name: string
  online: boolean
  afk: boolean
  alive: boolean
  cardCount: number
  hand: EkCard[] | null
}

export interface EkRank {
  seatNo: number
  name: string
  score: number
  rank: number
}

export interface EkSnapshot {
  status: EkStatus
  phase: EkPhase
  currentSeatNo: number | null
  pendingDrawCount: number
  pendingExplodeSeat: number | null
  myPendingExplode: boolean
  drawPileSize: number
  players: EkPlayer[]
  rankings: EkRank[]
  winnerSeatNo: number | null
}

export function listRooms(): Promise<EkRoomListData> {
  return rawRequest.get('/api/ek/rooms')
}

export function createRoom(playerName: string, maxPlayers?: number): Promise<EkRoomData> {
  return rawRequest.post('/api/ek/rooms', { playerName, maxPlayers })
}

export function takeSeat(roomId: string, playerName: string, seatNo?: number): Promise<EkRoomData> {
  return rawRequest.post(`/api/ek/rooms/${roomId}/seat`, { playerName, seatNo })
}

export function standUp(roomId: string, playerName: string): Promise<EkRoomData> {
  return rawRequest.post(`/api/ek/rooms/${roomId}/stand`, { playerName })
}

export function getRoom(roomId: string, playerName?: string): Promise<EkRoomData> {
  return rawRequest.get(`/api/ek/rooms/${roomId}`, { params: { playerName } })
}
