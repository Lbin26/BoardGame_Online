import { rawRequest } from '@/utils/request'

export interface UnoSeat {
  seatNo: number
  name: string | null
  online: boolean
  afk: boolean
}

export type UnoStatus = 'WAITING' | 'PLAYING' | 'FINISHED' | 'CLOSED'
export type UnoColor = 'RED' | 'YELLOW' | 'GREEN' | 'BLUE' | 'WILD'
export type UnoCardType = 'NUMBER' | 'SKIP' | 'REVERSE' | 'DRAW2' | 'WILD' | 'WILD_DRAW4'

export interface UnoRoomInfo {
  roomId: string
  hostName: string
  maxPlayers: number
  status: UnoStatus
  seats: UnoSeat[]
  mySeatNo: number | null
  afkPlayers: string[]
}

export interface UnoRoomListItem {
  roomId: string
  hostName: string
  maxPlayers: number
  seatedCount: number
  status: UnoStatus
}

export interface UnoRoomListData {
  rooms: UnoRoomListItem[]
  waitingCount: number
  playingCount: number
}

export interface UnoRoomData {
  success: boolean
  room?: UnoRoomInfo
  error?: string
}

export interface UnoCard {
  cardId: string
  color: UnoColor
  type: UnoCardType
  number: number
  points: number
}

/**
 * 按收件人个性化快照：players[].hand 只有本人非 null，
 * 其他人只给 cardCount。切勿把整份快照当公共数据缓存或转发。
 */
export interface UnoWindow {
  seatNo: number
  deadlineMs: number
}

export interface UnoSnapshot {
  status: UnoStatus
  currentSeatNo: number | null
  currentColor: UnoColor | null
  direction: number
  topCard: UnoCard | null
  drawPileSize: number
  discardPileSize: number
  players: UnoPlayer[]
  rankings: UnoRank[]
  winnerSeatNo: number | null
  winnerScore: number
  /** 抓喊窗口：本人剩余 1 张时开启，deadlineMs 为服务端截止时间戳 */
  pendingUno: UnoWindow | null
}

export interface UnoPlayer {
  seatNo: number
  name: string
  online: boolean
  afk: boolean
  cardCount: number
  /** null 表示他人手牌不可见 */
  hand: UnoCard[] | null
}

export interface UnoRank {
  seatNo: number
  name: string
  handScore: number
  score: number
  rank: number
}

export function listRooms(): Promise<UnoRoomListData> {
  return rawRequest.get('/api/uno/rooms')
}

export function createRoom(playerName: string, maxPlayers?: number): Promise<UnoRoomData> {
  return rawRequest.post('/api/uno/rooms', { playerName, maxPlayers })
}

export function takeSeat(roomId: string, playerName: string, seatNo?: number): Promise<UnoRoomData> {
  return rawRequest.post(`/api/uno/rooms/${roomId}/seat`, { playerName, seatNo })
}

export function standUp(roomId: string, playerName: string): Promise<UnoRoomData> {
  return rawRequest.post(`/api/uno/rooms/${roomId}/stand`, { playerName })
}

export function getRoom(roomId: string, playerName?: string): Promise<UnoRoomData> {
  return rawRequest.get(`/api/uno/rooms/${roomId}`, { params: { playerName } })
}
