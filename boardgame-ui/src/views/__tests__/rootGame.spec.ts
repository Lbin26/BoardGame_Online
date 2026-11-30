import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'

const mocks = vi.hoisted(() => ({
  push: vi.fn(),
  replace: vi.fn(),
  go: vi.fn(),
  route: { params: { roomId: 'ABC123' } as Record<string, string> },
  store: { isLogin: true, userInfo: { userName: 'bob' } as { userName: string } | null, fetchProfile: vi.fn() },
  send: vi.fn(() => true),
  fakeRef: (v: any) => ({ value: v, __v_isRef: true }),
  onMessage: null as ((msg: any) => void) | null,
  roomData: { success: true, room: null as any },
  chatSend: vi.fn(() => true),
}))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: mocks.push, replace: mocks.replace, go: mocks.go }),
  useRoute: () => mocks.route,
}))
vi.mock('@/store/user', () => ({ useUserStore: () => mocks.store }))
vi.mock('element-plus', async (importOriginal) => {
  const actual = await importOriginal<typeof import('element-plus')>()
  return { ...actual, ElMessage: { warning: vi.fn(), error: vi.fn(), success: vi.fn() } }
})
vi.mock('@/api/root', () => ({
  getRoom: vi.fn(async () => mocks.roomData),
  listRooms: vi.fn(async () => ({ rooms: [] })),
  createRoom: vi.fn(),
  takeSeat: vi.fn(async () => ({ success: true })),
  standUp: vi.fn(async () => ({ success: true })),
}))
vi.mock('@/composables/useGameWebSocket', () => ({
  useGameWebSocket: (opts: any) => {
    mocks.onMessage = opts.onMessage
    return {
      connected: mocks.fakeRef(true),
      replacedNotice: mocks.fakeRef(false),
      send: mocks.send,
      connect: vi.fn(),
      markServerClosed: vi.fn(),
      close: vi.fn(),
      resume: vi.fn(),
    }
  },
}))

import RootGame from '@/views/rootGame/index.vue'

enableAutoUnmount(afterEach)

function seat(seatNo: number, name: string | null, factionCode: string, factionName: string, color: string) {
  return { seatNo, factionCode, factionName, color, name, online: !!name, afk: false }
}

function waitingRoom() {
  return {
    roomId: 'ABC123',
    hostName: 'alice',
    maxPlayers: 4,
    status: 'WAITING',
    seats: [
      seat(1, 'alice', 'MARQUISE', '猫侯爵', '#d98c3f'),
      seat(2, 'bob', 'EYRIE', '鹰王朝', '#3f7fd9'),
      seat(3, null, 'ALLIANCE', '林地联盟', '#4a9e4a'),
      seat(4, null, 'VAGABOND', '流浪者', '#c9a227'),
    ],
    mySeatNo: 2,
    afkPlayers: [],
  }
}

function turnSnapshot(overrides: Record<string, any> = {}) {
  return {
    type: 'STATE_SYNC',
    payload: {
      phase: 'TURN',
      step: 'DAY',
      round: 1,
      currentSeatNo: 2,
      victoryTarget: 30,
      actionsLeft: 3,
      stepConfirms: [],
      players: [
        { seatNo: 1, factionCode: 'MARQUISE', factionName: '猫侯爵', color: '#d98c3f', name: 'alice', online: true, afk: false, vp: 4, cards: 3, warriors: 3, buildings: 2, tokens: 0, scoreDetail: '木材 2' },
        { seatNo: 2, factionCode: 'EYRIE', factionName: '鹰王朝', color: '#3f7fd9', name: 'bob', online: true, afk: false, vp: 2, cards: 3, warriors: 3, buildings: 1, tokens: 0, scoreDetail: '巢穴计分' },
      ],
      clearings: [
        { id: 'c1', name: '白鼠原', suit: 'MOUSE', slots: 2, rulerSeatNo: 0, pieces: [] },
        { id: 'c4', name: '鼠巢', suit: 'MOUSE', slots: 2, rulerSeatNo: 2, pieces: [{ seatNo: 2, kind: 'WARRIOR', count: 3 }] },
      ],
      myHand: [
        { key: 'craft-mouse-0', suit: 'MOUSE', name: '剑', kind: 'CRAFT', vp: 1, craftable: true, imageKey: 'card-sword' },
        { key: 'dom-bird', suit: 'BIRD', name: '支配·BIRD', kind: 'DOMINANCE', vp: 0, craftable: false, imageKey: 'card-dominancebird' },
      ],
      deckCount: 40,
      dominance: null,
      events: [{ seq: 1, code: 'TURN_START', message: '轮到 bob 行动', data: {} }],
      rankings: [],
      ...overrides,
    },
  }
}

function mountPage() {
  return mount(RootGame, { global: { plugins: [ElementPlus] } })
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.roomData.room = waitingRoom()
  mocks.onMessage = null
  mocks.route.params = { roomId: 'ABC123' }
})

describe('Root 对局页', () => {
  it('等待区渲染四个派系卡，房主可开始、非房主不可', async () => {
    const wrapper = mountPage()
    await flushPromises()
    expect(wrapper.findAll('.faction-card').length).toBe(4)
    expect(wrapper.text()).toContain('猫侯爵')
    expect(wrapper.text()).toContain('流浪者')
    // bob 非房主，看不到开始按钮
    expect(wrapper.find('.waiting-actions .primary').exists()).toBe(false)
  })

  it('房主看到开始按钮并发送 START_GAME', async () => {
    mocks.roomData.room = { ...waitingRoom(), hostName: 'bob' }
    const wrapper = mountPage()
    await flushPromises()
    const btn = wrapper.find('.waiting-actions .primary')
    expect(btn.exists()).toBe(true)
    await btn.trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'START_GAME', payload: {} })
  })

  it('对局区渲染地图棋盘、派系板素材与手牌', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    expect(wrapper.findAll('.node').length).toBe(13)
    expect(wrapper.findAll('.faction-card').length).toBe(0)
    expect(wrapper.findAll('.sc-art').length).toBe(0)
    expect(wrapper.findAll('.hand-card').length).toBe(2)
    expect(wrapper.find('.faction-panel-art').exists()).toBe(true)
    expect(wrapper.find('.faction-panel-art').attributes('src')).toContain('/art/root/panel/eyrie-front.webp')
    expect(wrapper.text()).toContain('长兔谷')
    expect(wrapper.text()).toContain('白鼠原')
  })

  it('页眉不显示轮数，只在目标信息里显示声望', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    expect(wrapper.find('.bar-center').text()).not.toContain('第 1 轮')
    expect(wrapper.find('.bar-center').text()).toContain('目标 30 声望')
    expect(wrapper.find('.status-bar').text()).not.toContain('第 1 轮')
  })

  it('双击手牌显示卡牌技能效果并可关闭', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    await wrapper.findAll('.hand-card')[0].trigger('dblclick')
    await flushPromises()
    const effect = wrapper.find('.card-effect')
    expect(effect.exists()).toBe(true)
    expect(effect.text()).toContain('剑')
    expect(effect.text()).toContain('制作后获得「剑」物品')
    await wrapper.find('.ce-close').trigger('click')
    expect(wrapper.find('.card-effect').exists()).toBe(false)
  })

  it('左侧显示个人行动流程、右侧显示聊天与行动播报', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    const rail = wrapper.find('.side-rail')
    expect(rail.exists()).toBe(true)
    expect(rail.findAll('.flow-list > li').length).toBe(3)
    expect(rail.text()).toContain('黎明')
    expect(rail.text()).toContain('白天')
    expect(rail.text()).toContain('夜晚')
    expect(rail.text()).toContain('鹰王朝')
    expect(wrapper.find('.root-room.phase-day').exists()).toBe(true)
    expect(wrapper.find('.game-main .status-bar').exists()).toBe(true)
    expect(wrapper.find('.right-rail .chat-panel').exists()).toBe(true)
    expect(wrapper.find('.right-rail .event-list').exists()).toBe(true)
  })

  it('黎明/夜晚按服务端 step 切换背景，5 秒后可确认且需全员确认', async () => {
    vi.useFakeTimers()
    try {
      const wrapper = mountPage()
      await flushPromises()
      mocks.onMessage!(turnSnapshot({ step: 'DAWN', stepConfirms: [1], actionsLeft: 0 }))
      await flushPromises()
      expect(wrapper.find('.root-room.phase-dawn').exists()).toBe(true)
      expect(wrapper.find('.action-row').exists()).toBe(false)
      const confirmCard = wrapper.find('.confirm-card')
      expect(confirmCard.exists()).toBe(true)
      expect(confirmCard.text()).toContain('alice')
      expect(confirmCard.text()).toContain('已确认')
      expect(confirmCard.text()).toContain('bob')
      expect(confirmCard.find('.confirm-btn').attributes('disabled')).toBeDefined()
      vi.advanceTimersByTime(5000)
      await flushPromises()
      await confirmCard.find('.confirm-btn').trigger('click')
      expect(mocks.send).toHaveBeenCalledWith({ type: 'CONFIRM_PHASE', payload: {} })

      mocks.onMessage!(turnSnapshot({ step: 'DUSK', stepConfirms: [] }))
      await flushPromises()
      expect(wrapper.find('.root-room.phase-night').exists()).toBe(true)
      expect(wrapper.find('.confirm-card').text()).toContain('确认夜晚')
    } finally {
      vi.useRealTimers()
    }
  })

  it('轮到自己时可搜刮/制作/行军/战斗/结束回合，非本人回合只读', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    expect(wrapper.find('.action-row').exists()).toBe(true)
    const buttons = wrapper.findAll('.action-row > .act-btn')
    await buttons[0].trigger('click') // 搜刮
    expect(mocks.send).toHaveBeenCalledWith({ type: 'ACTION', payload: { action: 'GATHER' } })
    // 手牌第一张可制作，点选后制作
    await wrapper.findAll('.hand-card')[0].trigger('click')
    await buttons[1].trigger('click') // 制作
    expect(mocks.send).toHaveBeenCalledWith({ type: 'ACTION', payload: { action: 'CRAFT', cardKey: 'craft-mouse-0' } })
    // 行军模式：点按钮后再点目标清空地
    await buttons[2].trigger('click') // MOVE 模式
    await wrapper.findAll('.node')[0].trigger('click') // c1
    expect(mocks.send).toHaveBeenCalledWith({ type: 'ACTION', payload: { action: 'MOVE', clearingId: 'c1' } })
    // 快速攻击 alice（座位 1）
    const attack = wrapper.findAll('.battle-group .act-btn')
    await attack[0].trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'ACTION', payload: { action: 'BATTLE', targetSeatNo: 1 } })
    // 结束回合在 action-row 最后一个按钮
    await buttons[buttons.length - 1].trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'END_TURN', payload: {} })

    // 切到别人回合
    mocks.onMessage!(turnSnapshot({ currentSeatNo: 1 }))
    await flushPromises()
    expect(wrapper.find('.action-row').exists()).toBe(false)
  })

  it('对局结束渲染最终排名', async () => {
    const wrapper = mountPage()
    await flushPromises()
    // 先进入对局态，再通过 GAME_OVER 下发排名（与后端协议一致）
    mocks.onMessage!(turnSnapshot({ phase: 'FINISHED' }))
    await flushPromises()
    mocks.onMessage!({
      type: 'GAME_OVER',
      payload: {
        rankings: [
          { seatNo: 1, name: 'alice', factionName: '猫侯爵', vp: 30, rankNo: 1 },
          { seatNo: 2, name: 'bob', factionName: '鹰王朝', vp: 12, rankNo: 2 },
        ],
      },
    })
    await flushPromises()
    const items = wrapper.findAll('.rank-list li')
    expect(items.length).toBe(2)
    expect(items[0].classes()).toContain('winner')
    expect(wrapper.text()).toContain('30 声望')
  })

  it('进入对局后收到聊天消息可展示', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    mocks.onMessage!({ type: 'CHAT', playerName: 'alice', payload: { text: '你好' } })
    await flushPromises()
    expect(wrapper.text()).toContain('alice：你好')
  })
})
