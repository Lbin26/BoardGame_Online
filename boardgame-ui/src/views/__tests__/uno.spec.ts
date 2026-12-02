import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { nextTick } from 'vue'
import ElementPlus from 'element-plus'

const mocks = vi.hoisted(() => ({
  push: vi.fn(),
  replace: vi.fn(),
  go: vi.fn(),
  send: vi.fn(() => true),
  onMessage: null as ((msg: any) => void) | null,
  fakeRef: (v: any) => ({ value: v, __v_isRef: true }),
  room: {
    roomId: 'ABC123',
    hostName: 'bob',
    maxPlayers: 6,
    status: 'WAITING',
    mySeatNo: 1,
    afkPlayers: [],
    seats: [
      { seatNo: 1, name: 'bob', online: true, afk: false },
      { seatNo: 2, name: 'alice', online: true, afk: false },
      { seatNo: 3, name: null, online: false, afk: false },
      { seatNo: 4, name: null, online: false, afk: false },
      { seatNo: 5, name: null, online: false, afk: false },
      { seatNo: 6, name: null, online: false, afk: false },
    ],
  },
}))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: mocks.push, replace: mocks.replace, go: mocks.go }),
  useRoute: () => ({ params: { roomId: 'ABC123' } }),
}))
vi.mock('@/api/uno', () => ({
  getRoom: vi.fn(async () => ({ success: true, room: mocks.room })),
  takeSeat: vi.fn(async () => ({ success: true })),
  standUp: vi.fn(async () => ({ success: true })),
}))
vi.mock('@/api/ludo', () => ({
  getRoom: vi.fn(async () => ({ success: true, room: mocks.room })),
  takeSeat: vi.fn(async () => ({ success: true })),
  standUp: vi.fn(async () => ({ success: true })),
}))
vi.mock('@/composables/useRoomEntry', () => ({
  useRoomEntry: (opts: any) => {
    opts.playerName.value = 'bob'
    opts.applyRoom({ success: true, room: mocks.room })
    return { enter: vi.fn() }
  },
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
    }
  },
}))

import UnoGame from '@/views/uno/index.vue'
import LudoGame from '@/views/ludo/index.vue'

enableAutoUnmount(afterEach)

function mountUno() {
  return mount(UnoGame, { global: { plugins: [ElementPlus] } })
}

const snapshot = {
  status: 'PLAYING',
  currentSeatNo: 2,
  currentColor: 'RED',
  direction: 1,
  topCard: { cardId: 'R3', color: 'RED', type: 'NUMBER', number: 3, points: 3 },
  drawPileSize: 40,
  discardPileSize: 1,
  players: [
    {
      seatNo: 1,
      name: 'bob',
      online: true,
      afk: false,
      cardCount: 2,
      hand: [
        { cardId: 'R5', color: 'RED', type: 'NUMBER', number: 5, points: 5 },
        { cardId: 'B2', color: 'BLUE', type: 'NUMBER', number: 2, points: 2 },
      ],
    },
    { seatNo: 2, name: 'alice', online: true, afk: false, cardCount: 5, hand: null },
  ],
  rankings: [],
  winnerSeatNo: null,
  winnerScore: 0,
  pendingUno: null,
}

describe('UNO 房间页', () => {
  beforeEach(() => {
    mocks.room.status = 'WAITING'
    mocks.onMessage = null
    vi.clearAllMocks()
  })

  it('页眉为三段式公用布局，等待房间为公用座位网格', async () => {
    const w = mountUno()
    await flushPromises()

    expect(w.find('.room-bar').exists()).toBe(true)
    expect(w.find('.bar-left').text()).toContain('ABC123')
    expect(w.find('.bar-center').text()).toContain('规则')
    expect(w.find('.bar-right').text()).toContain('回到大厅')
    expect(w.find('.bar-right').text()).toContain('解散')
    expect(w.findAll('.seat-grid .seat-card')).toHaveLength(6)
    expect(w.find('.seat-grid').text()).toContain('房主')
    expect(w.find('.seat-grid').text()).toContain('在线')
    expect(w.find('.waiting-ops .primary').exists()).toBe(true)
    expect(w.find('.player-flow').exists()).toBe(false)
  })

  it('页眉下的玩家流程显示牌数，桌面下方不再重复显示', async () => {
    mocks.room.status = 'PLAYING'
    const w = mountUno()
    await flushPromises()
    mocks.onMessage?.({ type: 'STATE_SYNC', payload: snapshot })
    await nextTick()

    expect(w.find('.player-flow').exists()).toBe(true)
    expect(w.find('.flow-steps').text()).toContain('2 张')
    expect(w.find('.flow-steps').text()).toContain('5 张')
    expect(w.find('.flow-step.current').text()).toContain('alice')
    expect(w.find('.flow-now').text()).toContain('顺时针')
    expect(w.find('.table .card-back .count').exists()).toBe(false)
    // 牌背不再印 UNO 字样，只剩右侧那个功能性喊 UNO 按钮
    expect(w.find('.opponents-row .back-mark').exists()).toBe(false)
    expect(w.find('.opponents-row').text()).not.toContain('UNO')
    expect(w.find('.draw-pile .pile-back').exists()).toBe(false)
    expect(w.find('.draw-pile').text()).not.toContain('UNO')
    expect(w.find('.my-head strong').text()).toBe('我的手牌')
    expect(w.find('.pile-info').text()).toContain('出牌堆')

    // 三栏：左=摸牌堆、中=出牌堆、右=喊 UNO；流程节点用箭头连接
    const zones = w.findAll('.center > div').map((z) => z.classes())
    expect(zones[0]).toContain('draw-pile')
    expect(zones[1]).toContain('discard-pile')
    expect(zones[2]).toContain('uno-zone')
    expect(w.find('.draw-pile .pile-label').text()).toBe('摸牌堆')
    expect(w.find('.discard-pile .pile-label').text()).toBe('出牌堆')
    expect(w.findAll('.flow-arrow')).toHaveLength(1)
    expect(w.find('.flow-arrow').text()).toBe('→')
    expect(w.find('.uno-zone svg.horn').exists()).toBe(true)
    expect(w.find('.uno-zone .uno-box').text()).toBe('UNO')
    expect(w.find('.uno-zone .uno-call').attributes('disabled')).toBeDefined()
    expect(w.find('.uno-buttons .uno-call').exists()).toBe(true)
    expect(w.find('.uno-buttons .uno-catch').exists()).toBe(false)
  })

  it('对手上排不再摆背面朝上的牌，牌数只在出牌流程上显示', async () => {
    mocks.room.status = 'PLAYING'
    const w = mountUno()
    await flushPromises()
    mocks.onMessage?.({ type: 'STATE_SYNC', payload: snapshot })
    await nextTick()

    expect(w.find('.opponents-row .card-back').exists()).toBe(false)
    expect(w.find('.opponents-row').text()).toContain('alice')
    expect(w.find('.flow-steps').text()).toContain('5 张')
  })

  it('牌桌下方有聊天与行动日志栏，消息和出牌事件都会入栏', async () => {
    mocks.room.status = 'PLAYING'
    const w = mountUno()
    await flushPromises()

    const panels = w.findAll('.bottom-panels > .panel')
    expect(panels).toHaveLength(2)
    expect(panels[0].text()).toContain('玩家聊天')
    expect(panels[1].text()).toContain('行动日志')

    mocks.onMessage?.({ type: 'CHAT', playerName: 'alice', payload: { text: '大家好' } })
    mocks.onMessage?.({
      type: 'CARD_PLAYED',
      playerName: 'alice',
      payload: { playerName: 'alice', card: snapshot.topCard, effect: 'NONE' },
    })
    mocks.onMessage?.({ type: 'CARD_DRAWN', payload: { playerName: 'bob', count: 2 } })
    await nextTick()

    expect(w.find('.chat-box').text()).toContain('大家好')
    expect(w.find('.event-list').text()).toContain('打出 红3')
    expect(w.find('.event-list').text()).toContain('摸了 2 张牌')

    await w.find('.chat-input input').setValue('轮到我了')
    await w.find('.chat-send').trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'CHAT', payload: { text: '轮到我了' } })
  })

  it('反转后流程顺序、箭头与方向文案同步变化', async () => {
    mocks.room.status = 'PLAYING'
    const w = mountUno()
    await flushPromises()
    mocks.onMessage?.({ type: 'STATE_SYNC', payload: { ...snapshot, direction: -1 } })
    await nextTick()

    const steps = w.findAll('.flow-step')
    expect(steps[0].text()).toContain('alice')
    expect(steps[1].text()).toContain('bob')
    expect(w.find('.flow-arrow').text()).toBe('←')
    expect(w.find('.flow-now').text()).toContain('逆时针')
  })

  it('本人回合标记可出牌并禁用不可出的牌', async () => {
    mocks.room.status = 'PLAYING'
    const w = mountUno()
    await flushPromises()
    mocks.onMessage?.({ type: 'STATE_SYNC', payload: { ...snapshot, currentSeatNo: 1 } })
    await nextTick()

    const cards = w.findAll('.hand .card')
    expect(cards).toHaveLength(2)
    expect(cards[0].classes()).toContain('playable')
    // 只用淡绿边框表达，不再有「可出」角标或文字
    expect(cards[0].find('.play-tag').exists()).toBe(false)
    expect(cards[0].text()).not.toContain('可出')
    expect(cards[0].attributes('disabled')).toBeUndefined()
    expect(cards[1].classes()).toContain('blocked')
    expect(cards[1].attributes('disabled')).toBeDefined()
    expect(w.find('.playable-hint').text()).toContain('1 张能跟')
    expect(w.find('.playable-hint').text()).not.toContain('可出')
    expect(w.find('.draw-pile .pile-hint').text()).not.toContain('可出')
    expect(w.find('.draw-pile .pile-btn').attributes('disabled')).toBeDefined()

    await cards[0].trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'PLAY_CARD', payload: { cardId: 'R5' } })
  })

  it('窗口期内右侧喇叭按钮可点击并发送 CALL_UNO', async () => {
    mocks.room.status = 'PLAYING'
    const w = mountUno()
    await flushPromises()
    mocks.onMessage?.({
      type: 'STATE_SYNC',
      payload: {
        ...snapshot,
        currentSeatNo: 1,
        pendingUno: { seatNo: 1, deadlineMs: Date.now() + 2000 },
      },
    })
    await nextTick()

    const btn = w.find('.uno-zone .uno-call')
    expect(btn.attributes('disabled')).toBeUndefined()
    expect(btn.find('.uno-box').text()).toBe('UNO')
    expect(w.find('.uno-zone .pile-hint').text()).toContain('快喊')
    expect(w.find('.uno-catch').exists()).toBe(false)
    await btn.trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'CALL_UNO', payload: {} })
  })

  it('别人 2 秒没喊后，抓喊按钮才与喊 UNO 并列出现；本人忘喊不出现', async () => {
    mocks.room.status = 'PLAYING'
    const w = mountUno()
    await flushPromises()

    // 窗口未结束：只有喊 UNO 按钮
    mocks.onMessage?.({
      type: 'STATE_SYNC',
      payload: { ...snapshot, pendingUno: { seatNo: 2, deadlineMs: Date.now() + 5000 } },
    })
    await nextTick()
    expect(w.find('.uno-buttons .uno-call').exists()).toBe(true)
    expect(w.find('.uno-buttons .uno-catch').exists()).toBe(false)

    // 别人超时：并列出现抓喊
    mocks.onMessage?.({
      type: 'STATE_SYNC',
      payload: { ...snapshot, pendingUno: { seatNo: 2, deadlineMs: Date.now() - 1000 } },
    })
    await nextTick()
    expect(w.find('.uno-buttons .uno-call').exists()).toBe(true)
    expect(w.find('.uno-buttons .uno-catch').exists()).toBe(true)
    expect(w.find('.uno-catch').text()).toContain('自动罚 2 张')
    expect(w.find('.uno-zone .pile-label').text()).toContain('抓喊')

    // 自己忘喊不能抓自己
    mocks.onMessage?.({
      type: 'STATE_SYNC',
      payload: { ...snapshot, pendingUno: { seatNo: 1, deadlineMs: Date.now() - 1000 } },
    })
    await nextTick()
    expect(w.find('.uno-catch').exists()).toBe(false)
  })

  it('点击抓喊只发 CATCH_UNO，由服务端自动罚牌并防重复点击', async () => {
    mocks.room.status = 'PLAYING'
    const w = mountUno()
    await flushPromises()
    mocks.onMessage?.({
      type: 'STATE_SYNC',
      payload: { ...snapshot, pendingUno: { seatNo: 2, deadlineMs: Date.now() - 1000 } },
    })
    await nextTick()

    const btn = w.find('.uno-catch')
    expect(btn.attributes('disabled')).toBeUndefined()
    await btn.trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'CATCH_UNO', payload: {} })
    expect(mocks.send).toHaveBeenCalledTimes(1)
    expect(w.find('.uno-catch').attributes('disabled')).toBeDefined()
    expect(w.find('.uno-catch').text()).toContain('罚牌中')

    // 服务端罚完清空 pendingUno，抓喊按钮自动收起
    mocks.onMessage?.({ type: 'STATE_SYNC', payload: { ...snapshot, pendingUno: null } })
    await nextTick()
    expect(w.find('.uno-catch').exists()).toBe(false)
  })
})

describe('飞行棋房间页', () => {
  beforeEach(() => {
    mocks.room.status = 'WAITING'
    mocks.onMessage = null
    vi.clearAllMocks()
  })

  it('与 UNO 共用三段式页眉和座位网格', async () => {
    const w = mount(LudoGame, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    expect(w.find('.room-bar').exists()).toBe(true)
    expect(w.find('.bar-left').text()).toContain('ABC123')
    expect(w.find('.bar-center').text()).toContain('规则')
    expect(w.find('.bar-right').text()).toContain('解散')
    expect(w.findAll('.seat-grid .seat-card')).toHaveLength(6)
    expect(w.find('.player-flow').exists()).toBe(false)
  })

  it('页眉下的玩家流程显示终点进度，侧栏不再重复', async () => {
    mocks.room.status = 'PLAYING'
    const w = mount(LudoGame, { global: { plugins: [ElementPlus] } })
    await flushPromises()
    mocks.onMessage?.({
      type: 'STATE_SYNC',
      payload: {
        phase: 'AWAIT_ROLL',
        status: 'PLAYING',
        currentSeatNo: 2,
        dice: null,
        pieces: [],
        lastEvent: null,
        rankings: [
          { seatNo: 1, playerName: 'bob', rank: 2, finishedCount: 1 },
          { seatNo: 2, playerName: 'alice', rank: 1, finishedCount: 3 },
        ],
      },
    })
    await nextTick()

    expect(w.find('.player-flow').exists()).toBe(true)
    expect(w.find('.flow-steps').text()).toContain('1/4')
    expect(w.find('.flow-steps').text()).toContain('3/4')
    expect(w.find('.flow-step.current').text()).toContain('alice')
    expect(w.findAll('.flow-arrow')).toHaveLength(1)
    expect(w.find('.flow-arrow').text()).toBe('→')
    expect(w.find('.pile').exists()).toBe(false)
  })
})
