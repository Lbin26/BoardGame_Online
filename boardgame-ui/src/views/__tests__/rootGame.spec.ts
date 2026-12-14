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
  return { ...actual, ElMessage: { warning: vi.fn(), error: vi.fn(), success: vi.fn(), info: vi.fn() } }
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
        { seatNo: 1, factionCode: 'MARQUISE', factionName: '猫侯爵', color: '#d98c3f', name: 'alice', online: true, afk: false, vp: 4, cards: 3, warriors: 3, buildings: 2, tokens: 0, scoreDetail: '木材 2', craftPieces: { MOUSE: 1, RABBIT: 0, FOX: 0, BIRD: 1 } },
        { seatNo: 2, factionCode: 'EYRIE', factionName: '鹰王朝', color: '#3f7fd9', name: 'bob', online: true, afk: false, vp: 2, cards: 3, warriors: 3, buildings: 1, tokens: 0, scoreDetail: '巢穴计分', craftPieces: { MOUSE: 1, RABBIT: 0, FOX: 0, BIRD: 1 } },
      ],
      clearings: [
        { id: 'c1', name: '白鼠原', suit: 'MOUSE', slots: 2, rulerSeatNo: 0, pieces: [], ruleScores: [{ seatNo: 1, score: 0 }], buildingCounts: {} },
        { id: 'c4', name: '鼠巢', suit: 'MOUSE', slots: 2, rulerSeatNo: 2, pieces: [{ seatNo: 2, kind: 'WARRIOR', count: 3 }], ruleScores: [{ seatNo: 2, score: 4 }, { seatNo: 1, score: 1 }], buildingCounts: { NEST: 1 } },
      ],
      myHand: [
        { key: 'card-sword', suit: 'MOUSE', name: '剑', kind: 'CRAFT', vp: 2, craftable: true, imageKey: 'card-sword', craftCost: 2, effect: 'ITEM:SWORD' },
        { key: 'card-dominancebird', suit: 'BIRD', name: '支配（鸟）', kind: 'DOMINANCE', vp: 0, craftable: false, imageKey: 'card-dominancebird', craftCost: 0, effect: 'DOMINANCE_DIAGONAL' },
      ],
      deckCount: 40,
      dominance: null,
      events: [{ seq: 1, code: 'TURN_START', message: '轮到 bob 行动', data: {} }],
      rankings: [],
      ...overrides,
    },
  }
}

function setupSnapshot(setup: Record<string, any> = {}) {
  return {
    type: 'STATE_SYNC',
    payload: {
      ...turnSnapshot().payload,
      phase: 'SETUP',
      step: 'DAWN',
      actionsLeft: 0,
      setup: {
        stage: 'CAT_KEEP',
        actorSeatNo: 1,
        hint: '猫侯爵：选择一处角落清空地建造城堡',
        clearings: ['c1', 'c3', 'c10', 'c12'],
        buildings: [],
        leaders: [],
        vagabonds: [],
        ...setup,
      },
    },
  }
}

/** 把 bob 放到指定座位，便于测试不同派系的布置控件 */
function bobAt(seatNo: number) {
  const base = waitingRoom()
  return {
    ...base,
    mySeatNo: seatNo,
    seats: base.seats.map((s) => s.seatNo === seatNo
      ? { ...s, name: 'bob' }
      : s.name === 'bob' ? { ...s, name: 'alice' } : s),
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

  it('对局区渲染地图棋盘与手牌，无派系面板大图', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    expect(wrapper.findAll('.node').length).toBe(13)
    expect(wrapper.findAll('.faction-card').length).toBe(0)
    expect(wrapper.findAll('.sc-art').length).toBe(0)
    expect(wrapper.findAll('.hand-card').length).toBe(2)
    expect(wrapper.find('.faction-panel-art').exists()).toBe(false)
    expect(wrapper.find('.faction-panel-section').exists()).toBe(false)
    expect(wrapper.text()).toContain('长兔谷')
    expect(wrapper.text()).toContain('白鼠原')
  })

  it('页眉显示轮数与目标声望，状态栏替换为分数统计条', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    expect(wrapper.find('.bar-center').text()).toContain('第 1 轮')
    expect(wrapper.find('.bar-center').text()).toContain('目标 30 声望')
    expect(wrapper.find('.status-bar').exists()).toBe(false)
    const strip = wrapper.find('.score-strip')
    expect(strip.exists()).toBe(true)
    expect(strip.text()).toContain('alice')
    expect(strip.text()).toContain('bob')
    expect(strip.text()).toContain('剩 3 点行动')
    expect(strip.text()).not.toContain('我的座位')
    expect(strip.text()).not.toContain('等待')
  })

  it('对局区按设计图分三栏并在底部显示派系建筑区', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    expect(wrapper.find('.side-rail .action-flow').exists()).toBe(true)
    expect(wrapper.findAll('.side-rail .flow-seg').length).toBe(3)
    expect(wrapper.find('.game-main .score-board').exists()).toBe(false)
    expect(wrapper.find('.game-main .score-strip').exists()).toBe(true)
    expect(wrapper.find('.game-main .map-board').exists()).toBe(true)
    expect(wrapper.find('.right-rail .trait-panel').exists()).toBe(true)
    expect(wrapper.find('.right-rail .hand-panel').exists()).toBe(true)
    expect(wrapper.find('.faction-board').exists()).toBe(true)
    // 鹰王朝：鸟巢 + 法令区
    expect(wrapper.find('.faction-board').text()).toContain('鸟巢')
    expect(wrapper.find('.faction-board').text()).toContain('法令区')
    // 底部建筑区不再使用面板图
    expect(wrapper.find('.faction-board .fb-panel-art').exists()).toBe(false)
    // 被动技能取自官方面板 traits
    expect(wrapper.find('.trait-panel').text()).toContain('森林之主')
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

  it('悬浮手牌展示卡牌类型、效果与制作费用', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    await wrapper.findAll('.hand-card')[0].trigger('mouseenter')
    await flushPromises()
    const tip = wrapper.find('.card-hover-tip')
    expect(tip.exists()).toBe(true)
    expect(tip.text()).toContain('剑')
    expect(tip.text()).toContain('卡牌类型')
    expect(tip.text()).toContain('制作卡')
    expect(tip.text()).toContain('制作费用')
    expect(tip.text()).toContain('2 个鼠制作件（当前 1）')
    expect(tip.text()).toContain('2 声望')
    await wrapper.findAll('.hand-card')[0].trigger('mouseleave')
    expect(wrapper.find('.card-hover-tip').exists()).toBe(false)
  })

  it('选中清空地显示统治分与建筑子类型统计', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    await wrapper.findAll('.node')[3].trigger('click') // c4
    await flushPromises()
    const detail = wrapper.find('.clearing-detail').text()
    expect(detail).toContain('统治分')
    expect(detail).toContain('bob:4')
    expect(detail).toContain('alice:1')
    expect(detail).toContain('鸟巢×1')
  })

  it('左侧三段式天色行动区，右侧仅保留被动技能与手牌（无聊天/播报）', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    const rail = wrapper.find('.side-rail')
    expect(rail.exists()).toBe(true)
    expect(rail.findAll('.flow-seg').length).toBe(3)
    expect(rail.text()).toContain('黎明')
    expect(rail.text()).toContain('白天')
    expect(rail.text()).toContain('夜晚')
    expect(rail.text()).toContain('从此选择行动')
    expect(rail.text()).toContain('鹰王朝')
    expect(wrapper.find('.root-room.phase-day').exists()).toBe(true)
    expect(wrapper.find('.game-main .score-strip').exists()).toBe(true)
    expect(wrapper.find('.chat-panel').exists()).toBe(false)
    expect(wrapper.find('.event-list').exists()).toBe(false)
    // 开局布置面板不在左下角，而是移到中栏
    expect(wrapper.find('.side-rail .setup-panel').exists()).toBe(false)
  })

  it('黎明自动结算不发确认、夜晚自动确认，均无手动确认卡片', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot({ step: 'DAWN', stepConfirms: [1], actionsLeft: 0 }))
    await flushPromises()
    expect(wrapper.find('.root-room.phase-dawn').exists()).toBe(true)
    expect(wrapper.find('.day-actions').exists()).toBe(false)
    expect(wrapper.find('.confirm-card').exists()).toBe(false)
    // 黎明由服务端自动推进，前端不再发送确认
    expect(mocks.send).not.toHaveBeenCalledWith({ type: 'CONFIRM_PHASE', payload: {} })

    mocks.onMessage!(turnSnapshot({ step: 'DUSK', stepConfirms: [] }))
    await flushPromises()
    expect(wrapper.find('.root-room.phase-night').exists()).toBe(true)
    expect(wrapper.find('.confirm-card').exists()).toBe(false)
    // 夜晚仍需全员确认，前端自动补发一次
    expect(mocks.send).toHaveBeenCalledWith({ type: 'CONFIRM_PHASE', payload: {} })
  })

  it('白天行动按派系分组：鹰王朝第 1 锻造、第 2 结算法令，未接入项不发包', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    expect(wrapper.find('.day-actions').exists()).toBe(true)
    const groups = wrapper.findAll('.day-action-group')
    expect(groups.length).toBe(2)
    expect(groups[0].find('.dag-head').text()).toContain('锻造')
    expect(groups[1].find('.dag-head').text()).toContain('结算法令')
    // 结算法令尚未接入引擎：标为未接入，点击只提示不发 ACTION
    const decree = groups[1].findAll('.day-item').find((b) => b.text().includes('结算法令'))!
    expect(decree.classes()).toContain('pending')
    await decree.trigger('click')
    expect(mocks.send).not.toHaveBeenCalledWith({ type: 'ACTION', payload: expect.anything() })
  })

  it('猫咪派系白天行动列出行军/建造/战斗/加班/征兵', async () => {
    mocks.roomData.room = bobAt(1)
    // 让座位 1（猫咪）由 bob 操作且轮到他，才能看到派系行动
    const base = turnSnapshot()
    const players = base.payload.players.map((p: any) =>
      p.seatNo === 1 ? { ...p, name: 'bob' } : p)
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot({ currentSeatNo: 1, players }))
    await flushPromises()
    const groups = wrapper.findAll('.day-action-group')
    expect(groups.length).toBe(2)
    const step2 = groups[1].text()
    for (const label of ['行军', '建造', '战斗', '加班', '征兵']) expect(step2).toContain(label)
    // 加班/征兵是官方行动但引擎未接入
    const pending = groups[1].findAll('.day-item.pending')
    expect(pending.length).toBe(2)
  })

  it('轮到自己时可搜刮/锻造/行军/战斗/结束回合，非本人回合只读', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(turnSnapshot())
    await flushPromises()
    expect(wrapper.find('.day-actions').exists()).toBe(true)
    const item = (label: string) => wrapper.findAll('.day-item').find((b) => b.text().includes(label))!
    await item('搜刮').trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'ACTION', payload: { action: 'GATHER' } })
    // 手牌第一张可制作，点选后锻造
    await wrapper.findAll('.hand-card')[0].trigger('click')
    await item('锻造').trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'ACTION', payload: { action: 'CRAFT', cardKey: 'card-sword' } })
    // 行军模式：先点有己方棋子的 c4 作为起点，再点 c1 作为终点
    await item('行军').trigger('click')
    await wrapper.findAll('.node')[0].trigger('click') // c1 没有己方棋子，不能作为起点
    expect(mocks.send).not.toHaveBeenCalledWith({ type: 'ACTION', payload: expect.objectContaining({ action: 'MOVE' }) })
    await wrapper.findAll('.node')[3].trigger('click') // c4：己方士兵（CLEARINGS 顺序第 4 个）
    expect(wrapper.text()).toContain('起点：鼠巢')
    await wrapper.findAll('.node')[0].trigger('click') // c1：终点
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'ACTION',
      payload: { action: 'MOVE', clearingId: 'c4', targetClearingId: 'c1', pieces: {} },
    })
    // 棋子选择器：指定只搬 2 名士兵
    await item('行军').trigger('click')
    await wrapper.findAll('.node')[3].trigger('click') // c4
    const plus = wrapper.findAll('.move-row')[0].findAll('button')[1]
    await plus.trigger('click')
    await plus.trigger('click')
    await wrapper.findAll('.node')[0].trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'ACTION',
      payload: { action: 'MOVE', clearingId: 'c4', targetClearingId: 'c1', pieces: { WARRIOR: 2 } },
    })
    // 快速攻击 alice（座位 1）
    const attack = wrapper.findAll('.battle-group .act-btn')
    await attack[0].trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'ACTION', payload: { action: 'BATTLE', targetSeatNo: 1 } })
    await wrapper.find('.act-btn.end').trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'END_TURN', payload: {} })

    // 切到别人回合
    mocks.onMessage!(turnSnapshot({ currentSeatNo: 1 }))
    await flushPromises()
    expect(wrapper.find('.day-actions').exists()).toBe(false)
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

  it('SETUP 阶段显示布置面板，非决策者只能等待', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(setupSnapshot({ actorSeatNo: 1 }))
    await flushPromises()
    expect(wrapper.find('.setup-panel').exists()).toBe(true)
    expect(wrapper.text()).toContain('开局布置')
    expect(wrapper.text()).toContain('等待 alice 完成布置')
    expect(wrapper.find('.setup-options').exists()).toBe(false)
    expect(wrapper.findAll('.node.setup-target').length).toBe(0)
  })

  it('猫选城堡时高亮四角，点选后发 SETUP_CHOICE', async () => {
    mocks.roomData.room = bobAt(1)
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(setupSnapshot({ actorSeatNo: 1 }))
    await flushPromises()
    expect(wrapper.findAll('.node.setup-target').length).toBe(4)
    await wrapper.findAll('.node')[0].trigger('click') // c1
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'SETUP_CHOICE', payload: { clearingId: 'c1' },
    })
  })

  it('猫布置建筑需先选建筑再点地图，两个参数一起发送', async () => {
    mocks.roomData.room = bobAt(1)
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!(setupSnapshot({
      stage: 'CAT_BUILDINGS',
      actorSeatNo: 1,
      hint: '猫侯爵：选择一座建筑，再点选城堡相邻的清空地',
      clearings: ['c2', 'c4'],
      buildings: ['RECRUITER', 'WORKSHOP'],
    }))
    await flushPromises()
    const options = wrapper.findAll('.setup-option')
    expect(options.length).toBe(2)
    await options[0].trigger('click') // 征兵处
    await wrapper.findAll('.node')[1].trigger('click') // c2
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'SETUP_CHOICE', payload: { clearingId: 'c2', buildingType: 'RECRUITER' },
    })
  })

  it('鹰选领袖与游侠选身份分别发送对应 key', async () => {
    const eyrie = mountPage()
    await flushPromises()
    mocks.onMessage!(setupSnapshot({
      stage: 'EYRIE_LEADER',
      actorSeatNo: 2,
      leaders: [{ key: 'DESPOT', label: '专制者', detail: '偏爱征兵与行军' }],
    }))
    await flushPromises()
    await eyrie.find('.setup-option').trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'SETUP_CHOICE', payload: { leaderKey: 'DESPOT' },
    })

    mocks.roomData.room = bobAt(4)
    const vagabond = mountPage()
    await flushPromises()
    mocks.onMessage!(setupSnapshot({
      stage: 'VAGABOND_IDENTITY',
      actorSeatNo: 4,
      vagabonds: [{ key: 'THIEF', label: '盗贼', detail: '灯具 + 风筝' }],
    }))
    await flushPromises()
    await vagabond.find('.setup-option').trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'SETUP_CHOICE', payload: { vagabondKey: 'THIEF' },
    })
  })
})
