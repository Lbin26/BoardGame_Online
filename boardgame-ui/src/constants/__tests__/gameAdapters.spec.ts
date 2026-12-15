import { beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  chess: { listRooms: vi.fn(), getRoom: vi.fn(), createRoom: vi.fn() },
  splendor: { listRooms: vi.fn(), getRoom: vi.fn(), createRoom: vi.fn() },
  hg: { listRooms: vi.fn(), getRoom: vi.fn(), createRoom: vi.fn() },
  ma: { listRooms: vi.fn(), getRoom: vi.fn(), createRoom: vi.fn() },
  throne: { listRooms: vi.fn(), getRoom: vi.fn(), createRoom: vi.fn() },
  root: { listRooms: vi.fn(), getRoom: vi.fn(), createRoom: vi.fn() },
  monopoly: { listRooms: vi.fn(), getRoom: vi.fn(), createRoom: vi.fn() },
}))

vi.mock('@/api/xiangqi', () => mocks.chess)
vi.mock('@/api/splendor', () => mocks.splendor)
vi.mock('@/api/halliGalli', () => mocks.hg)
vi.mock('@/api/magicalAthlete', () => mocks.ma)
vi.mock('@/api/diceThrone', () => mocks.throne)
vi.mock('@/api/root', () => mocks.root)
vi.mock('@/api/monopoly', () => mocks.monopoly)

import { PLAYABLE_ADAPTERS, adapterByGameCode, adapterOf } from '@/constants/gameAdapters'

describe('game adapters registry', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('可玩桌游都注册了路由与容量范围', () => {
    expect(PLAYABLE_ADAPTERS.map((a) => a.key)).toEqual(['xiangqi', 'splendor', 'halliGalli', 'magicalAthlete', 'diceThrone', 'incanGold', 'root', 'ludo', 'uno', 'explodingKittens', 'monopoly'])
    expect(adapterOf('halliGalli')!.route('ABC123')).toBe('/halli-galli/ABC123')
    expect(adapterOf('magicalAthlete')!.route('ABC123')).toBe('/magical-athlete/ABC123')
    expect(adapterOf('diceThrone')!.route('ABC123')).toBe('/dice-throne/ABC123')
    expect(adapterOf('diceThrone')!.capacities).toEqual([2, 3, 4])
    expect(adapterOf('root')!.route('ABC123')).toBe('/root/ABC123')
    expect(adapterOf('splendor')!.capacities).toEqual([2, 3, 4])
    expect(adapterOf('halliGalli')!.capacities).toEqual([2, 3, 4, 5, 6])
    expect(adapterOf('magicalAthlete')!.capacities).toEqual([2, 3, 4, 5, 6])
    expect(adapterOf('root')!.capacities).toEqual([2, 3, 4])
    expect(adapterOf('ludo')!.route('ABC123')).toBe('/ludo/ABC123')
    expect(adapterOf('ludo')!.capacities).toEqual([2, 3, 4])
    expect(adapterOf('uno')!.route('ABC123')).toBe('/uno/ABC123')
    expect(adapterOf('uno')!.capacities).toEqual([2, 3, 4, 5, 6])
    expect(adapterOf('explodingKittens')!.route('ABC123')).toBe('/exploding-kittens/ABC123')
    expect(adapterOf('monopoly')!.route('ABC123')).toBe('/monopoly/ABC123')
    expect(adapterOf('monopoly')!.capacities).toEqual([2, 3, 4, 5, 6, 7, 8])
    expect(adapterOf('explodingKittens')!.capacities).toEqual([2, 3, 4, 5])
    expect(adapterOf('unknown')).toBeUndefined()
  })

  it('数据库 game_code 能反查到适配器（halli_galli / magical_athlete）', () => {
    expect(adapterByGameCode('halli_galli')!.key).toBe('halliGalli')
    expect(adapterByGameCode('magical_athlete')!.key).toBe('magicalAthlete')
    expect(adapterByGameCode('dice_throne')!.key).toBe('diceThrone')
    expect(adapterByGameCode('exploding_kittens')!.key).toBe('explodingKittens')
    expect(adapterByGameCode('monopoly')!.key).toBe('monopoly')
    expect(adapterByGameCode('splendor')!.label).toBe('璀璨宝石 Splendor')
    expect(adapterByGameCode('xiangqi')!.route('R1')).toBe('/game/R1')
    expect(adapterByGameCode('nope')).toBeUndefined()
    expect(adapterByGameCode(null)).toBeUndefined()
  })

  it('象棋房间列表归一化为房主/座位数/容量', async () => {
    mocks.chess.listRooms.mockResolvedValue({
      rooms: [{ roomId: 'C1', redPlayerName: 'alice', blackPlayerName: null, status: 'WAITING' }],
      waitingCount: 1,
      playingCount: 0,
    })

    const data = await adapterOf('xiangqi')!.listRooms()
    expect(data.rooms).toEqual([
      { roomId: 'C1', hostName: 'alice', maxPlayers: 2, seatedCount: 1, status: 'WAITING' },
    ])
  })

  it('德国心脏病探测按 name 字段统计座位', async () => {
    mocks.hg.getRoom.mockResolvedValue({
      success: true,
      room: {
        roomId: 'H1',
        hostName: 'alice',
        maxPlayers: 6,
        status: 'PLAYING',
        seats: [
          { seatNo: 1, name: 'alice', online: true, afk: false },
          { seatNo: 2, name: null, online: false, afk: false },
        ],
        mySeatNo: 1,
        afkPlayers: [],
      },
    })

    const probe = await adapterOf('halliGalli')!.probeRoom('H1', 'alice')
    expect(probe).toMatchObject({
      success: true,
      status: 'PLAYING',
      hostName: 'alice',
      maxPlayers: 6,
      seatedCount: 1,
    })
    expect(mocks.hg.getRoom).toHaveBeenCalledWith('H1', 'alice')
  })

  it('茂林源记探测与建房走 root api', async () => {
    mocks.root.getRoom.mockResolvedValue({
      success: true,
      room: {
        roomId: 'R1',
        hostName: 'alice',
        maxPlayers: 4,
        status: 'WAITING',
        seats: [
          { seatNo: 1, factionCode: 'MARQUISE', factionName: '猫侯爵', color: '#d98c3f', name: 'alice', online: true, afk: false },
          { seatNo: 2, factionCode: 'EYRIE', factionName: '鹰王朝', color: '#3f7fd9', name: null, online: false, afk: false },
        ],
        mySeatNo: 1,
        afkPlayers: [],
      },
    })
    mocks.root.createRoom.mockResolvedValue({ success: true, room: { roomId: 'R2' } })

    const probe = await adapterOf('root')!.probeRoom('R1', 'alice')
    expect(probe).toMatchObject({ success: true, status: 'WAITING', hostName: 'alice', maxPlayers: 4, seatedCount: 1 })
    expect(mocks.root.getRoom).toHaveBeenCalledWith('R1', 'alice')

    const created = await adapterOf('root')!.createRoom('alice', 3)
    expect(created).toMatchObject({ success: true, roomId: 'R2' })
    expect(mocks.root.createRoom).toHaveBeenCalledWith('alice', 3)
  })

  it('王权骰铸探测与建房走 diceThrone api', async () => {
    mocks.throne.getRoom.mockResolvedValue({
      success: true,
      room: {
        roomId: 'T1',
        hostName: 'alice',
        maxPlayers: 2,
        status: 'WAITING',
        seats: [
          { seatNo: 1, name: 'alice', online: true, afk: false, heroId: 'fire-mage' },
          { seatNo: 2, name: null, online: false, afk: false, heroId: null },
        ],
        mySeatNo: 1,
        afkPlayers: [],
      },
    })
    mocks.throne.createRoom.mockResolvedValue({ success: true, room: { roomId: 'T2' } })

    const probe = await adapterOf('diceThrone')!.probeRoom('T1', 'alice')
    expect(probe).toMatchObject({ success: true, status: 'WAITING', hostName: 'alice', maxPlayers: 2, seatedCount: 1 })
    expect(mocks.throne.getRoom).toHaveBeenCalledWith('T1', 'alice')

    const created = await adapterOf('diceThrone')!.createRoom('alice', 2)
    expect(created).toMatchObject({ success: true, roomId: 'T2' })
    expect(mocks.throne.createRoom).toHaveBeenCalledWith('alice', 2)
  })
})
