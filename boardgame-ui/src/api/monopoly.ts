import { rawRequest } from '@/utils/request'

export interface MpSeat {
  seatNo: number
  name: string | null
  online: boolean
  afk: boolean
}

export interface MpRoom {
  roomId: string
  hostName: string
  maxPlayers: number
  status: string
  seats: MpSeat[]
  mySeatNo: number | null
  afkPlayers: string[]
}

export interface MpRoomListItem {
  roomId: string
  hostName: string
  maxPlayers: number
  seatedCount: number
  status: string
}

export interface MpRoomListData {
  rooms: MpRoomListItem[]
  waitingCount: number
  playingCount: number
}

export interface MpRoomData {
  success: boolean
  room?: MpRoom
  error?: string
}

/** 玩家公开状态（大富翁无隐藏信息） */
export interface MpPlayer {
  seatNo: number
  name: string
  online: boolean
  afk: boolean
  alive: boolean
  inJail: boolean
  jailTurns: number
  getOutCards: number
  cash: number
  position: number
  netWorth: number
  houses: Record<string, number>
}

export interface MpRank {
  seatNo: number
  name: string
  score: number
  rank: number
}

export interface MpSnapshot {
  status: string
  phase: 'ROLL' | 'BUY_DECISION' | 'BUILD' | 'FINISHED' | 'WAITING'
  currentSeatNo: number
  round: number
  pendingBuyIndex: number | null
  lastD1: number | null
  lastD2: number | null
  lastMessage: string
  /** tileIndex -> seatNo */
  ownership: Record<string, number>
  players: MpPlayer[]
  chanceAndCommunitySize: Record<string, number>
  rankings: MpRank[] | null
  winnerSeatNo: number | null
}

export function listRooms(): Promise<MpRoomListData> {
  return rawRequest.get('/api/mp/rooms')
}

export function createRoom(playerName: string, maxPlayers?: number): Promise<MpRoomData> {
  return rawRequest.post('/api/mp/rooms', { playerName, maxPlayers })
}

export function takeSeat(roomId: string, playerName: string, seatNo?: number): Promise<MpRoomData> {
  return rawRequest.post(`/api/mp/rooms/${roomId}/seat`, { playerName, seatNo })
}

export function standUp(roomId: string, playerName: string): Promise<MpRoomData> {
  return rawRequest.post(`/api/mp/rooms/${roomId}/stand`, { playerName })
}

export function getRoom(roomId: string, playerName?: string): Promise<MpRoomData> {
  return rawRequest.get(`/api/mp/rooms/${roomId}`, { params: { playerName } })
}
