import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { nextTick } from 'vue'
import ElementPlus, { ElMessageBox } from 'element-plus'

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
}))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: mocks.push, replace: mocks.replace, go: mocks.go }),
  useRoute: () => mocks.route,
}))
vi.mock('@/store/user', () => ({ useUserStore: () => mocks.store }))
vi.mock('element-plus', async (importOriginal) => {
  const actual = await importOriginal<typeof import('element-plus')>()
  return {
    ...actual,
    ElMessage: { warning: vi.fn(), error: vi.fn(), success: vi.fn() },
    ElMessageBox: { confirm: vi.fn(async () => 'confirm') },
  }
})
vi.mock('@/api/diceThrone', () => ({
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

import ThroneGame from '@/views/diceThrone/index.vue'

enableAutoUnmount(afterEach)

const HEROES = [
  {
    id: 'fire-mage',
    name: '火法',
    description: '远程法术爆发型英雄',
    diceFaces: [
      { value: 1, name: '火焰', icon: '🔥', color: '#ff6600' },
      { value: 2, name: '火焰', icon: '🔥', color: '#ff6600' },
      { value: 3, name: '火焰', icon: '🔥', color: '#ff6600' },
      { value: 4, name: '燃烧', icon: '💥', color: '#cc0000' },
      { value: 5, name: '火魂', icon: '💫', color: '#ff9900' },
      { value: 6, name: '流星', icon: '☄️', color: '#ff3366' },
    ],
    skills: [
      {
        id: 'fireball', name: '火球术', description: '造成火焰面数量×2点伤害',
        diceNeeds: [{ faceName: '火焰', count: 3, atLeast: true }], requirementText: '火焰×3+',
      },
      {
        id: 'flame-burst', name: '炎爆术', description: '造成6点伤害，额外投骰',
        diceNeeds: [
          { faceName: '火焰', count: 3, atLeast: false },
          { faceName: '流星', count: 1, atLeast: false },
        ],
        requirementText: '火焰×3、流星×1',
      },
    ],
    tokens: [
      { type: 'BURN', name: '灼烧', description: '维持阶段受到2点伤害，持续', maxStacks: 1, debuff: true },
      { type: 'FIRE_MASTERY', name: '火焰专精', description: '维持阶段必须移除1个，提升火焰类技能效果', maxStacks: 5, debuff: false },
    ],
  },
  {
    id: 'iron-sentinel',
    name: '铁卫',
    description: '近战坦克/控制型英雄',
    diceFaces: [
      { value: 1, name: '盾击', icon: '🛡️', color: '#4488cc' },
      { value: 2, name: '盾击', icon: '🛡️', color: '#4488cc' },
      { value: 3, name: '盾击', icon: '🛡️', color: '#4488cc' },
      { value: 4, name: '重斩', icon: '⚔️', color: '#aaaaaa' },
      { value: 5, name: '铁壁', icon: '🛡️', color: '#336699' },
      { value: 6, name: '复仇', icon: '💢', color: '#cc3333' },
    ],
    skills: [{
      id: 'shield-bash', name: '盾牌猛击', description: '造成盾击面数量点伤害',
      diceNeeds: [{ faceName: '盾击', count: 3, atLeast: true }], requirementText: '盾击×3+',
    }],
    tokens: [
      { type: 'IRON_WALL', name: '铁壁', description: '防御阶段每层额外获得1个防御骰', maxStacks: 3, debuff: false },
    ],
  },
]

function waitingRoom(host = 'alice', bobHero: string | null = null) {
  return {
    roomId: 'ABC123',
    hostName: host,
    maxPlayers: 2,
    status: 'WAITING',
    seats: [
      { seatNo: 1, name: 'alice', online: true, afk: false, heroId: 'fire-mage' },
      { seatNo: 2, name: 'bob', online: true, afk: false, heroId: bobHero },
    ],
    mySeatNo: 2,
    afkPlayers: [],
  }
}

function waitingSnapshot() {
  return {
    started: false,
    gameState: null,
    self: null,
    heroes: HEROES,
  }
}

function publicPlayer(id: string, name: string, heroId: string) {
  return {
    id, name, heroId, hp: 40, maxHp: 50, cp: 2, handSize: 2, deckSize: 10,
    discardSize: 0,
    tokens: [] as { type: string; stacks: number }[],
    upgrades: [] as string[],
    disconnected: false,
  }
}

function battleSnapshot(overrides: Record<string, any> = {}) {
  return {
    started: true,
    gameState: {
      roomId: 'ABC123',
      phase: 'ATTACK_ROLL',
      currentPlayerId: 'bob',
      roundNumber: 1,
      players: {
        alice: publicPlayer('alice', 'alice', 'iron-sentinel'),
        bob: publicPlayer('bob', 'bob', 'fire-mage'),
      },
      turnOrder: ['alice', 'bob'],
      diceRoll: {
        values: [1, 2, 3, 4, 5],
        faces: ['火焰', '火焰', '火焰', '燃烧', '火魂'],
        keptDice: [false, false, false, false, false],
        rerollsLeft: 2,
        maxRerolls: 2,
      },
      winnerId: null,
      winnerIds: [],
      log: [{ timestamp: 0, playerId: 'system', playerName: 'system', message: '对局开始', type: 'SYSTEM' }],
      ...overrides,
    },
    self: {
      ...publicPlayer('bob', 'bob', 'fire-mage'),
      hand: [
        { id: 'c1', defId: 'fm-inferno', name: '地狱火', type: 'ACTION', cpCost: 2, description: '造成3点伤害' },
        { id: 'c2', defId: 'fm-focus', name: '精神集中', type: 'ACTION', cpCost: 0, description: '抽2张牌' },
      ],
    },
    heroes: HEROES,
  }
}

function mountPage() {
  return mount(ThroneGame, { global: { plugins: [ElementPlus] } })
}

async function enterBattle(overrides: Record<string, any> = {}) {
  const wrapper = mountPage()
  await flushPromises()
  mocks.onMessage!({ type: 'GAME_START', payload: { snapshot: battleSnapshot(overrides) } })
  await flushPromises()
  return wrapper
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.roomData.room = waitingRoom()
  mocks.onMessage = null
  mocks.route.params = { roomId: 'ABC123' }
})

describe('王权投铸对局页', () => {
  it('等待区复用公共三段式页眉，展示座位卡与英雄卡', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!({ type: 'PLAYER_JOINED', playerName: 'bob', payload: { snapshot: waitingSnapshot() } })
    await flushPromises()

    expect(wrapper.find('.room-bar .bar-left').exists()).toBe(true)
    expect(wrapper.find('.room-bar .bar-center').text()).toContain('等待中')
    expect(wrapper.find('.room-bar .bar-right').text()).toContain('回到大厅')
    expect(wrapper.findAll('.seat-card').length).toBe(2)
    expect(wrapper.findAll('.hero-card').length).toBe(2)
    expect(wrapper.text()).toContain('火法')
    expect(wrapper.text()).toContain('铁卫')
    expect(wrapper.findAll('.hero-card')[0].text()).toContain('火焰×3+')
    expect(wrapper.findAll('.hero-card')[1].text()).toContain('盾击×3+')
  })

  it('房主在所有人选好英雄后才能开局，点击英雄回显选中态', async () => {
    mocks.roomData.room = waitingRoom('bob', null)
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!({ type: 'PLAYER_JOINED', playerName: 'bob', payload: { snapshot: waitingSnapshot() } })
    await flushPromises()

    const start = wrapper.find('.waiting-actions .primary')
    expect(start.exists()).toBe(true)
    expect(start.attributes('disabled')).toBeDefined()

    await wrapper.findAll('.hero-card')[0].trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'SELECT_HERO', payload: { heroId: 'fire-mage' } })
    await flushPromises()
    expect(wrapper.findAll('.hero-card')[0].classes()).toContain('picked')
    expect(wrapper.find('.waiting-actions .primary').attributes('disabled')).toBeUndefined()

    await wrapper.find('.waiting-actions .primary').trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'START_GAME', payload: {} })
  })

  it('其他玩家选英雄后通过 SEAT_CHANGED 实时刷新座位卡', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!({ type: 'PLAYER_JOINED', playerName: 'bob', payload: { snapshot: waitingSnapshot() } })
    await flushPromises()

    expect(wrapper.findAll('.seat-card')[0].text()).toContain('火法')

    const changed = waitingRoom('alice', null)
    changed.seats[0].heroId = 'iron-sentinel'
    mocks.onMessage!({ type: 'SEAT_CHANGED', playerName: 'alice', payload: { room: changed } })
    await flushPromises()

    const aliceSeat = wrapper.findAll('.seat-card')[0].text()
    expect(aliceSeat).toContain('铁卫')
    expect(aliceSeat).not.toContain('火法')
  })

  it('兼容旧版房间 VO 直接作为 payload 的 SEAT_CHANGED', async () => {
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!({ type: 'PLAYER_JOINED', playerName: 'bob', payload: { snapshot: waitingSnapshot() } })
    await flushPromises()

    const changed = waitingRoom('alice', null)
    changed.seats[0].heroId = 'iron-sentinel'
    mocks.onMessage!({ type: 'SEAT_CHANGED', playerName: 'alice', payload: changed })
    await flushPromises()

    expect(wrapper.findAll('.seat-card')[0].text()).toContain('铁卫')
  })

  it('对局区左=己方英雄、中=主操作、右=敌方英雄，页眉下单列阶段流程', async () => {
    const wrapper = await enterBattle()
    expect(wrapper.findAll('.phase-flow .flow-step').length).toBe(6)
    expect(wrapper.find('.phase-flow .flow-step.current').text()).toContain('进攻投掷')
    expect(wrapper.findAll('.phase-flow .flow-step.passed').length).toBe(3)
    expect(wrapper.find('.side-rail .hero-face-card').text()).toContain('你的英雄')
    expect(wrapper.find('.side-rail .hero-face-card').text()).toContain('火法')
    expect(wrapper.find('.game-main .dice-panel').exists()).toBe(true)
    expect(wrapper.find('.game-main .hand-panel').exists()).toBe(true)
    expect(wrapper.findAll('.right-rail .enemy-card').length).toBe(1)
    expect(wrapper.find('.right-rail .enemy-card').text()).toContain('alice')
    expect(wrapper.find('.right-rail .chat-panel').exists()).toBe(true)
    expect(wrapper.find('.game-main').text()).toContain('第 1 轮')
    expect(wrapper.find('.player-card').exists()).toBe(false)
    expect(wrapper.find('.log-panel').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('战斗日志')

    // 推进阶段在状态栏区块的最右边
    const statusMain = wrapper.find('.status-bar .status-main')
    const advance = wrapper.find('.status-bar .advance-btn')
    expect(advance.exists()).toBe(true)
    expect(advance.text()).toBe('推进阶段')
    expect(advance.element).toBe(statusMain.element.lastElementChild)
    expect(statusMain.text()).toContain('2号位')

    // 默认收起，点击玩家面板按钮才展开技能
    expect(wrapper.find('.side-rail .detail-expand').exists()).toBe(false)
    await wrapper.find('.side-rail .info-toggle').trigger('click')
    expect(wrapper.find('.side-rail .detail-expand').text()).toContain('火球术')
  })

  it('技能显示所需骰子类型与数量（含至少/恰好两种骰型）', async () => {
    const wrapper = await enterBattle()
    await wrapper.find('.side-rail .info-toggle').trigger('click')
    const brief = wrapper.findAll('.side-rail .detail-expand .need-chip')
    expect(brief.map((c) => c.text())).toEqual(['火焰×3+', '火焰×3、流星×1'])
    const buttons = wrapper.findAll('.skill-btn .need-chip')
    expect(buttons.map((c) => c.text())).toEqual(['火焰×3+', '火焰×3、流星×1'])
  })

  it('技能右上角显示罗马数字等级，升级后为 II', async () => {
    const snap = battleSnapshot()
    snap.self.upgrades = ['fireball']
    snap.gameState.players.alice.upgrades = ['shield-bash']
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!({ type: 'GAME_START', payload: { snapshot: snap } })
    await flushPromises()

    expect(wrapper.findAll('.skill-btn .level-badge').map((b) => b.text())).toEqual(['II', 'I'])
    await wrapper.find('.side-rail .info-toggle').trigger('click')
    expect(wrapper.findAll('.side-rail .skill-brief .level-badge').map((b) => b.text())).toEqual(['II', 'I'])
    await wrapper.find('.right-rail .enemy-card .info-toggle').trigger('click')
    expect(wrapper.find('.right-rail .enemy-card .skill-brief .level-badge').text()).toBe('II')
  })

  it('HP 变化弹出飘字并延时扣血/回血', async () => {
    const wrapper = await enterBattle()
    expect(wrapper.find('.side-rail .vital-row strong').text()).toContain('40')

    vi.useFakeTimers()
    const next = battleSnapshot()
    next.gameState.players.bob.hp = 34
    next.self.hp = 34
    next.gameState.players.alice.hp = 46
    mocks.onMessage!({ type: 'STATE_SYNC', payload: next })
    await nextTick()

    expect(wrapper.find('.side-rail .hp-float.damage').text()).toBe('-6')
    expect(wrapper.find('.right-rail .hp-float.heal').text()).toBe('+6')
    // 飘字先出现，血条数字仍保持旧值直到动画开始
    expect(wrapper.find('.side-rail .vital-row strong').text()).toContain('40')

    vi.advanceTimersByTime(240 + 3 * 90)
    await nextTick()
    const midHp = Number(wrapper.find('.side-rail .vital-row strong').text().split('/')[0].trim())
    expect(midHp).toBeLessThan(40)
    expect(midHp).toBeGreaterThan(34)

    vi.advanceTimersByTime(600)
    await nextTick()
    expect(wrapper.find('.side-rail .vital-row strong').text()).toContain('34')
    vi.useRealTimers()
  })

  it('可用技能与手牌显示绿框，状态与升级项改用中文名', async () => {
    const snap = battleSnapshot()
    snap.self.tokens = [{ type: 'FIRE_MASTERY', stacks: 2 }]
    snap.self.upgrades = ['fireball']
    snap.self.hand.push({
      id: 'c3', defId: 'expensive', name: '昂贵卡', type: 'ACTION', cpCost: 9, description: '测试',
    })
    snap.gameState.players.alice.tokens = [{ type: 'BURN', stacks: 1 }]

    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!({ type: 'GAME_START', payload: { snapshot: snap } })
    await flushPromises()

    expect(wrapper.find('.side-rail .token-row').text()).toContain('火焰专精')
    expect(wrapper.text()).not.toContain('FIRE_MASTERY')
    expect(wrapper.find('.side-rail .hfc-upgrades').text()).toContain('火球术')
    expect(wrapper.find('.right-rail .token-row').text()).toContain('灼烧')
    expect(wrapper.text()).not.toContain('BURN')

    // 火球术骰面满足、火球强化牌 CP 够 → 绿框；炎爆术骰面不满足、昂贵卡 CP 不足 → 不可用
    const usableSkills = wrapper.findAll('.skill-btn.usable')
    expect(usableSkills.length).toBe(1)
    expect(usableSkills[0].text()).toContain('火球术')
    const cards = wrapper.findAll('.hand-card')
    expect(cards[0].classes()).toContain('usable')
    expect(cards[1].classes()).toContain('usable')
    expect(cards[2].classes()).not.toContain('usable')
  })

  it('状态 token 显示图标与悬浮效果，专属指示物目录随面板展开', async () => {
    const snap = battleSnapshot()
    snap.self.tokens = [{ type: 'FIRE_MASTERY', stacks: 2 }]
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!({ type: 'GAME_START', payload: { snapshot: snap } })
    await flushPromises()

    // 状态 token：图标 + 中文名 + 层数 + 悬浮说明（后端下发的 description 优先）
    const chip = wrapper.find('.side-rail .token-chip')
    expect(chip.text()).toContain('火焰专精')
    expect(chip.text()).toContain('×2')
    expect(chip.attributes('title')).toContain('提升火焰类技能效果')
    expect(chip.find('.token-tip').text()).toContain('提升火焰类技能效果')
    expect(chip.find('.tc-icon img').exists()).toBe(true)
    expect(chip.classes()).toContain('buff')

    // 展开面板后出现专属指示物目录，逐条展示图标与效果
    await wrapper.find('.side-rail .info-toggle').trigger('click')
    const catalog = wrapper.findAll('.side-rail .token-catalog-item')
    expect(catalog.length).toBe(2)
    expect(catalog[0].text()).toContain('灼烧')
    expect(catalog[1].text()).toContain('火焰专精')
    expect(catalog[0].classes()).toContain('debuff')
    expect(catalog[1].classes()).toContain('buff')
  })

  it('状态 token 在服务端未下发定义时用内置元数据兜底', async () => {
    const snap = battleSnapshot()
    snap.self.tokens = [{ type: 'IRON_WALL', stacks: 1 }]
    // 移除服务端 token 定义，模拟旧服务端（空定义走内置兜底）
    snap.heroes = HEROES.map((h) => ({ ...h, tokens: [] }))
    const wrapper = mountPage()
    await flushPromises()
    mocks.onMessage!({ type: 'GAME_START', payload: { snapshot: snap } })
    await flushPromises()

    const chip = wrapper.find('.side-rail .token-chip')
    expect(chip.text()).toContain('铁壁')
    expect(chip.find('.token-tip').text()).toContain('防御骰')
    expect(chip.classes()).toContain('buff')
  })

  it('推进阶段按钮为圆角矩形并置于状态栏最右', async () => {
    const wrapper = await enterBattle()
    const advance = wrapper.find('.status-bar .advance-btn')
    const statusMain = wrapper.find('.status-bar .status-main')
    expect(advance.element).toBe(statusMain.element.lastElementChild)
    expect(wrapper.find('.advance-btn').classes()).toContain('advance-btn')
  })

  it('阶段流程随阶段广播推进并高亮当前节点', async () => {
    const wrapper = await enterBattle()
    expect(wrapper.find('.phase-flow .flow-step.current').text()).toContain('进攻投掷')

    const snapshot = battleSnapshot({ phase: 'DISCARD' })
    mocks.onMessage!({ type: 'STATE_SYNC', payload: snapshot })
    await flushPromises()
    expect(wrapper.find('.phase-flow .flow-step.current').text()).toContain('弃牌')
    expect(wrapper.findAll('.phase-flow .flow-step.passed').length).toBe(5)
  })

  it('已接入英雄立绘与骰面素材，缺失时回退文字', async () => {
    const waiting = mountPage()
    await flushPromises()
    mocks.onMessage!({ type: 'PLAYER_JOINED', playerName: 'bob', payload: { snapshot: waitingSnapshot() } })
    await flushPromises()
    expect(waiting.findAll('.hero-card .hero-icon img').length).toBe(2)

    const wrapper = await enterBattle()
    expect(wrapper.find('.side-rail .hfc-portrait img').exists()).toBe(true)
    expect(wrapper.find('.right-rail .enemy-card .hfc-portrait img').exists()).toBe(true)
    expect(wrapper.findAll('.dice-row .die-face img').length).toBe(5)
  })

  it('玩家面板展开后显示技能与按花色聚合的骰面点数/类型/数量', async () => {
    const wrapper = await enterBattle()
    await wrapper.find('.side-rail .info-toggle').trigger('click')
    const groups = wrapper.findAll('.side-rail .dice-group')
    expect(groups.length).toBe(4)
    expect(groups[0].text()).toContain('火焰')
    expect(groups[0].text()).toContain('1 / 2 / 3')
    expect(groups[0].text()).toContain('×3')
    expect(groups[3].text()).toContain('流星')
    expect(groups[3].text()).toContain('×1')
  })

  it('敌方英雄可通过标签切换，敌人面板同样可展开详情', async () => {
    const players = {
      alice: publicPlayer('alice', 'alice', 'iron-sentinel'),
      bob: publicPlayer('bob', 'bob', 'fire-mage'),
      carol: publicPlayer('carol', 'carol', 'fire-mage'),
    }
    const wrapper = await enterBattle({ players })
    const tabs = wrapper.findAll('.right-rail .enemy-tab')
    expect(tabs.length).toBe(2)
    expect(wrapper.find('.right-rail .enemy-card').text()).toContain('alice')

    await tabs[1].trigger('click')
    expect(wrapper.find('.right-rail .enemy-card').text()).toContain('carol')
    expect(wrapper.find('.right-rail .enemy-card').text()).toContain('火法')

    await wrapper.find('.right-rail .enemy-card .info-toggle').trigger('click')
    expect(wrapper.findAll('.right-rail .enemy-card .dice-group').length).toBe(4)
  })

  it('投骰、保留重投、技能与卡牌都走协议消息', async () => {
    const wrapper = await enterBattle()

    await wrapper.find('.dice-panel .primary').trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'ROLL_DICE', payload: {} })

    await wrapper.findAll('.die')[0].trigger('click')
    expect(wrapper.findAll('.die')[0].classes()).toContain('kept')
    const reroll = wrapper.findAll('.dice-panel .action-row > button')[1]
    await reroll.trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'ROLL_DICE',
      payload: { kept: [true, false, false, false, false] },
    })

    // 第一次点击只选中并请求预估，不直接释放
    await wrapper.findAll('.skill-btn')[0].trigger('click')
    expect(wrapper.findAll('.skill-btn')[0].classes()).toContain('selected')
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'PREVIEW_SKILL',
      payload: { skillId: 'fireball', targetId: 'alice', options: { consumeToken: true, conditionalToken: true } },
    })
    expect(mocks.send).not.toHaveBeenCalledWith(expect.objectContaining({ type: 'DECLARE_SKILL' }))

    mocks.onMessage!({
      type: 'SKILL_PREVIEW',
      payload: {
        skillId: 'fireball', skillName: '火球术', damageMin: 6, damageMax: 6, heal: 0,
        tokens: [], notes: [],
      },
    })
    await flushPromises()
    expect(wrapper.find('.skill-preview').text()).toContain('6~6')
    await wrapper.find('.skill-preview .primary').trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'DECLARE_SKILL',
      payload: {
        skillId: 'fireball', targetId: 'alice',
        options: { consumeToken: true, conditionalToken: true },
      },
    })

    await wrapper.findAll('.hand-card .hc-actions button')[0].trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'PLAY_CARD',
      payload: { cardId: 'c1', targetId: 'alice' },
    })
    await wrapper.findAll('.hand-card .hc-actions button')[1].trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'DISCARD_CARD', payload: { cardId: 'c1' } })

    await wrapper.find('.status-bar .advance-btn').trigger('click')
    expect(mocks.send).toHaveBeenCalledWith({ type: 'ADVANCE_PHASE', payload: {} })
  })

  it('可选 token 效果可勾选，释放前需要再次确认', async () => {
    const wrapper = await enterBattle()
    await wrapper.findAll('.skill-btn')[0].trigger('click')
    const preview = {
      skillId: 'fireball', skillName: '火球术', damageMin: 6, damageMax: 9, heal: 0,
      tokens: [{
        key: 'consume', type: 'FIRE_MASTERY', name: '火焰专精', description: '提升火焰类技能效果',
        optional: true, applied: true, stacks: 2, detail: '消耗 2 层换伤害',
      }],
      notes: ['附投骰随机追加 0~3 伤害'],
    }
    mocks.onMessage!({ type: 'SKILL_PREVIEW', payload: preview })
    await flushPromises()
    expect(wrapper.find('.skill-preview').text()).toContain('火焰专精')
    expect(wrapper.find('.skill-preview').text()).toContain('0~3')
    const checkbox = wrapper.find('.preview-tokens input')
    expect((checkbox.element as HTMLInputElement).checked).toBe(true)

    await checkbox.setValue(false)
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'PREVIEW_SKILL',
      payload: {
        skillId: 'fireball', targetId: 'alice',
        options: { consumeToken: false, conditionalToken: true },
      },
    })
    mocks.onMessage!({
      type: 'SKILL_PREVIEW',
      payload: { ...preview, tokens: [{ ...preview.tokens[0], applied: false }], damageMin: 6, damageMax: 6 },
    })
    await flushPromises()
    await wrapper.find('.preview-tokens input').setValue(true)
    mocks.onMessage!({ type: 'SKILL_PREVIEW', payload: preview })
    await flushPromises()

    await wrapper.find('.skill-preview .primary').trigger('click')
    await flushPromises()
    expect(ElMessageBox.confirm).toHaveBeenCalled()
    const message = String((ElMessageBox.confirm as any).mock.calls[0][0])
    expect(message).toContain('火焰专精')
    expect(mocks.send).toHaveBeenCalledWith({
      type: 'DECLARE_SKILL',
      payload: {
        skillId: 'fireball', targetId: 'alice',
        options: { consumeToken: true, conditionalToken: true },
      },
    })
  })

  it('非当前回合玩家只能观战，不能投骰或出牌', async () => {
    const wrapper = await enterBattle({ currentPlayerId: 'alice' })
    expect(wrapper.find('.dice-panel .primary').attributes('disabled')).toBeDefined()
    expect(wrapper.findAll('.hand-card .hc-actions button')[0].attributes('disabled')).toBeDefined()
    expect(wrapper.text()).toContain('等待 alice 行动')
  })

  it('聊天、顶号提示、规则入口与终局播报可用', async () => {
    const wrapper = await enterBattle()
    mocks.onMessage!({ type: 'CHAT', playerName: 'alice', payload: { text: '你好' } })
    await flushPromises()
    expect(wrapper.find('.right-rail .chat-panel').text()).toContain('alice：你好')

    await wrapper.find('.room-bar .bar-center button').trigger('click')
    expect(mocks.push).toHaveBeenCalledWith('/rules/diceThrone')

    mocks.onMessage!({ type: 'GAME_OVER', payload: { winnerNames: ['bob'] } })
    await flushPromises()
    expect(wrapper.find('.winner-bar').text()).toContain('bob 获胜')
  })

  it('系统托管与拒绝消息进入行动播报', async () => {
    const wrapper = await enterBattle()
    mocks.onMessage!({
      type: 'AUTO_ACTION',
      payload: { playerId: 'alice', action: 'ADVANCE', detail: '超时推进阶段' },
    })
    await flushPromises()
    expect(wrapper.find('.right-rail .event-list').text()).toContain('超时推进阶段')
  })
})
