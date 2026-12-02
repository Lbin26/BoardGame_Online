import { rawRequest } from '@/utils/request'

export interface LudoSeat {
  seatNo: number
  name: string | null
  online: boolean
  afk: boolean
}

export type LudoStatus = 'WAITING' | 'PLAYING' | 'FINISHED' | 'CLOSED'

export interface LudoRoomInfo {
  roomId: string
  hostName: string
  maxPlayers: number
  status: LudoStatus
  seats: LudoSeat[]
  mySeatNo: number | null
  afkPlayers: string[]
}

export interface LudoRoomListItem {
  roomId: string
  hostName: string
  maxPlayers: number
  seatedCount: number
  status: LudoStatus
}

export interface LudoRoomListData {
  rooms: LudoRoomListItem[]
  waitingCount: number
  playingCount: number
}

export interface LudoRoomData {
  success: boolean
  room?: LudoRoomInfo
  error?: string
}

export type LudoPieceState = 'AT_BASE' | 'ON_TRACK' | 'FINISHED'

export interface LudoPiece {
  seatNo: number
  playerName: string
  color: string
  pieceId: number
  state: LudoPieceState
  trackPos: number | null
  homePos: number | null
  progress: number
}

export interface LudoRank {
  seatNo: number
  playerName: string
  rank: number
  finishedCount: number
}

/** 飞行棋无隐藏信息，快照对所有玩家一致 */
export interface LudoSnapshot {
  phase: 'AWAIT_ROLL' | 'AWAIT_MOVE' | 'FINISHED'
  status: LudoStatus
  currentSeatNo: number | null
  dice: number | null
  pieces: LudoPiece[]
  lastEvent: string | null
  rankings: LudoRank[]
}

export function listRooms(): Promise<LudoRoomListData> {
  return rawRequest.get('/api/ludo/rooms')
}

export function createRoom(playerName: string, maxPlayers?: number): Promise<LudoRoomData> {
  return rawRequest.post('/api/ludo/rooms', { playerName, maxPlayers })
}

export function takeSeat(roomId: string, playerName: string, seatNo?: number): Promise<LudoRoomData> {
  return rawRequest.post(`/api/ludo/rooms/${roomId}/seat`, { playerName, seatNo })
}

export function standUp(roomId: string, playerName: string): Promise<LudoRoomData> {
  return rawRequest.post(`/api/ludo/rooms/${roomId}/stand`, { playerName })
}

export function getRoom(roomId: string, playerName?: string): Promise<LudoRoomData> {
  return rawRequest.get(`/api/ludo/rooms/${roomId}`, { params: { playerName } })
}
