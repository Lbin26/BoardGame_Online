<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import heroFireMageArt from '@/assets/dice-throne/hero-fire-mage.png'
import heroIronSentinelArt from '@/assets/dice-throne/hero-iron-sentinel.png'
import dieFlameArt from '@/assets/dice-throne/die-flame.png'
import dieBurnArt from '@/assets/dice-throne/die-burn.png'
import dieSoulArt from '@/assets/dice-throne/die-soul.png'
import dieMeteorArt from '@/assets/dice-throne/die-meteor.png'
import dieShieldArt from '@/assets/dice-throne/die-shield.png'
import dieSlashArt from '@/assets/dice-throne/die-slash.png'
import dieWallArt from '@/assets/dice-throne/die-wall.png'
import dieRevengeArt from '@/assets/dice-throne/die-revenge.png'

import * as api from '@/api/diceThrone'
import type {
  ThroneCard,
  ThroneDiceFaceGroup,
  ThroneRoomInfo,
  ThroneSkillOption,
  ThroneSkillPreview,
  ThroneSnapshot,
  ThroneTokenOption,
} from '@/api/diceThrone'
import { useChat, type ChatMessage } from '@/composables/useChat'
import { useGameWebSocket } from '@/composables/useGameWebSocket'
import { useRoomEntry } from '@/composables/useRoomEntry'
import { copyText } from '@/utils/clipboard'
import { resolveMySeat } from '@/utils/halliSeat'
import { goBackOrLobby } from '@/utils/navigation'

const router = useRouter()
const room = ref<ThroneRoomInfo | null>(null)
const snapshot = ref<ThroneSnapshot | null>(null)
const myName = ref('')
const targetId = ref('')
const notice = ref('')
const winnerNames = ref<string[]>([])
const chatBox = ref<HTMLElement | null>(null)
const keptDice = ref<boolean[]>([])
const actionLogs = ref<ChatMessage[]>([])
/** 玩家面板的详情展开态：self 表示己方，其余为玩家 id。 */
const expandedPlayers = ref<Record<string, boolean>>({})
/** 当前查看的敌方英雄；多敌人时通过右栏标签切换。 */
const selectedEnemyId = ref('')

/** 技能两段式释放：先点技能选中，再在预览面板确认释放。 */
const selectedSkillId = ref('')
const skillPreview = ref<ThroneSkillPreview | null>(null)
const tokenChoices = ref<Record<string, boolean>>({})

/**
 * 血条动画：服务端 HP 变化后先弹出飘字，再延迟逐帧扣/回血。
 * displayHp 是屏幕展示值，真实 HP 仍由 snapshot 驱动。
 */
interface HpFloat {
  id: number
  text: string
  kind: 'damage' | 'heal'
  offset: number
}
const displayHp = ref<Record<string, number>>({})
const hpFloats = ref<Record<string, HpFloat[]>>({})
const lastActualHp = new Map<string, number>()
const hpTimers = new Set<number>()
const hpPlayerTimers = new Map<string, Set<number>>()
let floatSeq = 0

function scheduleHpTimer(fn: () => void, delay: number, playerId?: string): void {
  const timer = window.setTimeout(() => {
    hpTimers.delete(timer)
    if (playerId) hpPlayerTimers.get(playerId)?.delete(timer)
    fn()
  }, delay)
  hpTimers.add(timer)
  if (playerId) {
    const owned = hpPlayerTimers.get(playerId) ?? new Set<number>()
    owned.add(timer)
    hpPlayerTimers.set(playerId, owned)
  }
}

function clearPlayerHpTimers(playerId: string): void {
  const owned = hpPlayerTimers.get(playerId)
  if (!owned) return
  for (const timer of owned) {
    clearTimeout(timer)
    hpTimers.delete(timer)
  }
  hpPlayerTimers.delete(playerId)
}

onUnmounted(() => {
  for (const timer of hpTimers) clearTimeout(timer)
  hpTimers.clear()
  hpPlayerTimers.clear()
})

function pushHpFloat(playerId: string, diff: number): void {
  const current = hpFloats.value[playerId] ?? []
  const float: HpFloat = {
    id: ++floatSeq,
    text: `${diff > 0 ? '+' : ''}${diff}`,
    kind: diff > 0 ? 'heal' : 'damage',
    offset: ((current.length % 3) - 1) * 26,
  }
  hpFloats.value = { ...hpFloats.value, [playerId]: [...current, float] }
  scheduleHpTimer(() => {
    const rest = (hpFloats.value[playerId] ?? []).filter((f) => f.id !== float.id)
    hpFloats.value = { ...hpFloats.value, [playerId]: rest }
  }, 1100)
}

function animateHp(playerId: string, from: number, to: number): void {
  clearPlayerHpTimers(playerId)
  const steps = 6
  for (let step = 1; step <= steps; step += 1) {
    const progress = step / steps
    scheduleHpTimer(() => {
      displayHp.value = {
        ...displayHp.value,
        [playerId]: Math.round(from + (to - from) * progress),
      }
    }, 240 + step * 90, playerId)
  }
}

/**
 * 状态指示物的内置元数据：中文名、效果说明、是否负面、兜底字形与主题色。
 * 后端下发的 tokens 定义优先（description/debuff），未下发时用这里兜底，避免旧服务端空白。
 */
interface TokenMeta {
  name: string
  description: string
  debuff: boolean
  glyph: string
  color: string
}

const TOKEN_META: Record<string, TokenMeta> = {
  KNOCKDOWN: {
    name: '倒地', debuff: true, glyph: '倒', color: '#b07ac1',
    description: '进攻投掷阶段开始前需花费 2 CP 移除，否则跳过进攻投掷并移除此指示物',
  },
  BURN: {
    name: '灼烧', debuff: true, glyph: '灼', color: '#d8623a',
    description: '维持阶段受到 2 点伤害，持续存在',
  },
  FIRE_MASTERY: {
    name: '火焰专精', debuff: false, glyph: '焰', color: '#d8623a',
    description: '维持阶段必须移除 1 个（冷却），可提升火焰类技能的效果',
  },
  STUN: {
    name: '眩晕', debuff: true, glyph: '晕', color: '#c08a3b',
    description: '不能执行任何行动，攻击结束后移除',
  },
  ARMOR_BREAK: {
    name: '破甲', debuff: true, glyph: '破', color: '#3a86c8',
    description: '受到攻击时每层额外受到 2 点伤害，持续存在',
  },
  IRON_WALL: {
    name: '铁壁', debuff: false, glyph: '壁', color: '#4a79a8',
    description: '防御阶段每层额外获得 1 个防御骰，受攻击结算后移除 1 层',
  },
  TAUNT: {
    name: '嘲讽', debuff: true, glyph: '嘲', color: '#ba374d',
    description: '下回合进攻投掷必须选择施加者为目标，回合结束时移除',
  },
  WEAKNESS: {
    name: '虚弱', debuff: true, glyph: '弱', color: '#47939c',
    description: '造成的伤害减半（向下取整），回合结束时移除',
  },
}

/** token 图标复用对应英雄的骰面美术，让每个英雄的指示物有独特视觉。 */
const TOKEN_ART: Record<string, string> = {
  BURN: dieBurnArt,
  IRON_WALL: dieWallArt,
  FIRE_MASTERY: dieFlameArt,
  KNOCKDOWN: dieMeteorArt,
  ARMOR_BREAK: dieSlashArt,
  TAUNT: dieRevengeArt,
  STUN: dieSoulArt,
}

const FALLBACK_META: TokenMeta = {
  name: '指示物', debuff: false, glyph: '◆', color: '#888888', description: '暂无效果说明',
}

function tokenMeta(type: string): TokenMeta {
  return TOKEN_META[type] ?? FALLBACK_META
}

function tokenName(type: string): string {
  return TOKEN_META[type]?.name ?? type
}

function tokenIcon(type: string): string | undefined {
  return TOKEN_ART[type]
}

/** 后端下发的英雄专属 token 定义（含官方效果说明与 debuff 标记）。 */
function heroTokenDef(heroId: string | null | undefined, type: string): ThroneTokenOption | undefined {
  return snapshot.value?.heroes
    .find((h) => h.id === heroId)?.tokens?.find((t) => t.type === type)
}

function tokenDescription(heroId: string | null | undefined, type: string): string {
  return heroTokenDef(heroId, type)?.description || tokenMeta(type).description
}

function tokenDebuff(heroId: string | null | undefined, type: string): boolean {
  return heroTokenDef(heroId, type)?.debuff ?? tokenMeta(type).debuff
}

/** 英雄专属指示物目录：后端定义了哪些就展示哪些，逐条并入图标/字形/主题色。 */
function heroTokens(heroId: string | null | undefined): Array<TokenMeta & { type: string }> {
  const defs = snapshot.value?.heroes.find((h) => h.id === heroId)?.tokens ?? []
  return defs.map((d) => ({
    type: d.type,
    name: d.name || tokenName(d.type),
    description: d.description || tokenMeta(d.type).description,
    debuff: d.debuff,
    glyph: tokenMeta(d.type).glyph,
    color: tokenMeta(d.type).color,
  }))
}

/** 升级项在服务端存的是技能 id，这里换成英雄定义里的中文技能名。 */
function upgradeNames(ids: string[], heroId: string | null | undefined): string {
  const skills = heroSkills(heroId)
  return ids.map((id) => skills.find((s) => s.id === id)?.name ?? id).join('、')
}

/** 技能等级徽标：未升级为 I，每升一级 +1；服务端当前每个技能最多升级一次。 */
const ROMAN_LEVELS = ['', 'I', 'II', 'III', 'IV', 'V', 'VI', 'VII', 'VIII', 'IX', 'X']
function skillLevel(skillId: string, upgrades: string[] | null | undefined): string {
  const count = (upgrades ?? []).filter((id) => id === skillId).length
  const level = count + 1
  return ROMAN_LEVELS[level] ?? `Lv.${level}`
}

/** 英雄展示元数据：立绘、文字徽章与主题色在这里做静态映射。 */
const HERO_META: Record<string, { icon: string; color: string; title: string; avatar: string }> = {
  'fire-mage': { icon: '炎', color: '#d8623a', title: '火法', avatar: heroFireMageArt },
  'iron-sentinel': { icon: '盾', color: '#4a79a8', title: '铁卫', avatar: heroIronSentinelArt },
}

/** 骰面名 → 美术资源；未配置的骰面回退为文字。 */
const DIE_ART: Record<string, string> = {
  火焰: dieFlameArt,
  燃烧: dieBurnArt,
  火魂: dieSoulArt,
  流星: dieMeteorArt,
  盾击: dieShieldArt,
  重斩: dieSlashArt,
  铁壁: dieWallArt,
  复仇: dieRevengeArt,
}

function dieArt(face: string | null | undefined): string | undefined {
  return DIE_ART[face ?? ''] ?? undefined
}

/** 实际阶段链；DEFENSE 是协议兼容值，不进入回合流程，故不展示。 */
const PHASE_STEPS = [
  { key: 'UPKEEP', label: '维持' },
  { key: 'INCOME', label: '收入' },
  { key: 'MAIN_1', label: '主阶段 1' },
  { key: 'ATTACK_ROLL', label: '进攻投掷' },
  { key: 'MAIN_2', label: '主阶段 2' },
  { key: 'DISCARD', label: '弃牌' },
]

function heroMeta(id: string | null | undefined) {
  return HERO_META[id ?? ''] ?? { icon: '英', color: '#888888', title: '英雄', avatar: '' }
}

function heroName(id: string | null | undefined): string {
  return snapshot.value?.heroes.find((h) => h.id === id)?.name ?? heroMeta(id).title
}

/** 技能骰型需求：结构化字段优先，旧服务端只有 description 时走 requirementText 兜底。 */
function skillNeedText(skill: ThroneSkillOption): string {
  if (skill.diceNeeds?.length) {
    return skill.diceNeeds.map((n) => `${n.faceName}×${n.count}${n.atLeast ? '+' : ''}`).join('、')
  }
  return skill.requirementText ?? ''
}

/** 屏幕展示 HP：动画期间用逐帧值，未开始动画时与服务端一致。 */
function hpValueOf(playerId: string | null | undefined, actual: number | null | undefined): number | null {
  if (playerId && displayHp.value[playerId] !== undefined) return displayHp.value[playerId]
  return typeof actual === 'number' ? actual : null
}

function hpPercent(hp: number | null, maxHp: number | null | undefined): string {
  if (hp === null || !maxHp) return '0%'
  return `${Math.max(0, Math.min(100, (hp / maxHp) * 100))}%`
}

function togglePlayerInfo(key: string): void {
  expandedPlayers.value = { ...expandedPlayers.value, [key]: !expandedPlayers.value[key] }
}

function isPlayerExpanded(key: string): boolean {
  return !!expandedPlayers.value[key]
}

/** 从服务端下发的英雄选项里取技能列表。 */
function heroSkills(heroId: string | null | undefined): ThroneSkillOption[] {
  return snapshot.value?.heroes.find((h) => h.id === heroId)?.skills ?? []
}

/** 把英雄的 6 面骰按花色聚合：点数列表、类型名、该花色面数。 */
function diceFaceGroups(heroId: string | null | undefined): ThroneDiceFaceGroup[] {
  const faces = snapshot.value?.heroes.find((h) => h.id === heroId)?.diceFaces ?? []
  const groups = new Map<string, ThroneDiceFaceGroup>()
  for (const face of faces) {
    const current = groups.get(face.name)
    if (current) {
      current.values.push(face.value)
      current.count += 1
    } else {
      groups.set(face.name, {
        name: face.name,
        values: [face.value],
        count: 1,
        icon: face.icon,
        color: face.color,
      })
    }
  }
  return [...groups.values()].sort((a, b) => a.values[0] - b.values[0])
}

/** 中立广播会丢 mySeatNo：用名字反查，避免刷新后座位显示错乱。 */
function adoptRoom(next: ThroneRoomInfo | null | undefined): void {
  if (!next) return
  room.value = {
    ...next,
    mySeatNo: resolveMySeat(next.seats, next.mySeatNo, myName.value, room.value?.mySeatNo ?? null),
  }
}

/** 按玩家顺序给名字稳定配色，聊天与播报共用 */
function nameClass(who: string): string {
  const players = Object.values(snapshot.value?.gameState?.players ?? {})
  const idx = players.findIndex((p) => p.id === who || p.name === who)
  return `pc-${idx >= 0 ? idx % 8 : 0}`
}

const { chatMessages, chatText, addChatMsg, sendChat } = useChat({
  send: (text) => send({ type: 'CHAT', payload: { text } }),
  classifyWho: (who) => (who === 'system' ? 'system' : nameClass(who)),
  scrollTarget: chatBox,
})

function appendAction(who: string, text: string): void {
  actionLogs.value.push({ who, text, whoClass: who === 'system' ? 'system' : nameClass(who) })
  if (actionLogs.value.length > 40) actionLogs.value.shift()
}

function handleMessage(msg: { type?: string; playerName?: string; payload?: Record<string, any> }): void {
  const type = msg?.type
  const payload = msg?.payload ?? {}
  switch (type) {
    case 'PLAYER_JOINED':
    case 'SEAT_CHANGED': {
      // 兼容旧版服务端：房间 VO 曾直接作为 payload 根节点下发，而不是包在 room 字段里。
      const nextRoom = (payload.room ?? (payload.seats ? payload : null)) as ThroneRoomInfo | null | undefined
      adoptRoom(nextRoom)
      if (payload.snapshot) snapshot.value = payload.snapshot as ThroneSnapshot
      break
    }
    case 'GAME_START':
      adoptRoom(payload.room as ThroneRoomInfo | undefined)
      snapshot.value = payload.snapshot as ThroneSnapshot
      winnerNames.value = []
      targetId.value = ''
      keptDice.value = []
      actionLogs.value = []
      notice.value = '对局开始'
      break
    case 'STATE_SYNC':
      if (payload) snapshot.value = payload as unknown as ThroneSnapshot
      break
    case 'PHASE_CHANGED':
      notice.value = `阶段推进：${phaseLabel.value}`
      break
    case 'DICE_RESULT': {
      const faces = (payload.faces as string[] | undefined) ?? []
      appendAction(msg.playerName ?? 'system', `投出骰子：${faces.join('、') || '—'}`)
      notice.value = '骰子已投出，可保留重投或声明技能'
      break
    }
    case 'SKILL_PREVIEW': {
      const preview = payload as unknown as ThroneSkillPreview
      if (preview?.skillId && preview.skillId === selectedSkillId.value) {
        skillPreview.value = preview
        for (const token of preview.tokens.filter((t) => t.optional)) {
          if (tokenChoices.value[token.key] === undefined) tokenChoices.value[token.key] = token.applied
        }
      }
      break
    }
    case 'SKILL_RESULT': {
      const skill = (payload.skillName as string) ?? '技能'
      const damage = (payload.damage as number) ?? 0
      appendAction(msg.playerName ?? 'system', `发动【${skill}】，造成 ${damage} 点伤害`)
      notice.value = `技能结算：造成 ${damage} 点伤害`
      break
    }
    case 'CARD_RESULT': {
      const text = (payload.message as string) ?? '卡牌已使用'
      appendAction(msg.playerName ?? 'system', text)
      notice.value = text
      break
    }
    case 'AUTO_ACTION':
      appendAction('system', `系统托管 ${payload.playerName ?? payload.playerId ?? ''}：${payload.detail ?? payload.action ?? ''}`)
      notice.value = '超时托管已代执行一步'
      break
    case 'GAME_OVER': {
      const names = (payload.winnerNames as string[] | undefined) ?? []
      winnerNames.value = names.length ? names : [String(payload.winnerName ?? payload.winnerId ?? '')]
      notice.value = `${winnerNames.value.join('、')} 获胜`
      appendAction('system', notice.value)
      break
    }
    case 'PLAYER_LEAVE':
      if (msg.playerName && room.value) {
        room.value = {
          ...room.value,
          seats: room.value.seats.map((s) => (s.name === msg.playerName ? { ...s, online: false } : s)),
        }
      }
      appendAction('system', `${msg.playerName ?? '玩家'} 离开了房间`)
      break
    case 'ACTION_REJECT':
      ElMessage.warning((payload.message as string) ?? '操作被拒绝')
      break
    case 'CHAT':
      addChatMsg(msg.playerName ?? '?', (payload.text as string) ?? '')
      break
    case 'ROOM_CLOSED':
      markServerClosed()
      ElMessage.warning(payload.reason ? `房间已关闭：${payload.reason}` : '房间已关闭')
      router.replace('/lobby')
      break
    default:
      break
  }
}

const { connected, replacedNotice, send, connect, markServerClosed } = useGameWebSocket({
  path: '/ws/dice-throne',
  roomId: () => room.value?.roomId,
  playerName: () => myName.value,
  onMessage: handleMessage,
  onDisconnected: () => { keptDice.value = [] },
})

useRoomEntry({
  gameKey: 'diceThrone',
  loginRedirect: (roomId) => `/dice-throne/${roomId}`,
  fetchRoom: api.getRoom,
  isValid: (data) => !!data.room,
  applyRoom: (data) => adoptRoom(data.room),
  playerName: myName,
  connect,
})

const roomId = computed(() => room.value?.roomId ?? '')
const mySeat = computed(() =>
  resolveMySeat(room.value?.seats, room.value?.mySeatNo, myName.value),
)
const isHost = computed(() => !!room.value && room.value.hostName === myName.value)
const seatCount = computed(() => room.value?.seats.filter((s) => !!s.name).length ?? 0)
const allReady = computed(() =>
  seatCount.value >= 2 &&
  !!room.value &&
  room.value.seats.filter((s) => !!s.name).every((s) => !!s.heroId),
)
const gameState = computed(() => snapshot.value?.gameState ?? null)
const self = computed(() => snapshot.value?.self ?? null)
const inGame = computed(() => !!snapshot.value?.started)
const dice = computed(() => gameState.value?.diceRoll ?? null)
const players = computed(() => Object.values(gameState.value?.players ?? {}))
/** 公共快照已经包含所有人；旧服务端若漏了本人，再用私有快照补齐。 */
const trackedPlayers = computed(() => {
  const list = players.value.slice()
  if (self.value && !list.some((p) => p.id === self.value!.id)) list.push(self.value)
  return list
})
watch(
  trackedPlayers,
  (list) => {
    const nextDisplay = { ...displayHp.value }
    for (const player of list) {
      const previous = lastActualHp.get(player.id)
      if (previous === undefined) {
        nextDisplay[player.id] = player.hp
      } else if (previous !== player.hp) {
        pushHpFloat(player.id, player.hp - previous)
        animateHp(player.id, nextDisplay[player.id] ?? previous, player.hp)
        if (nextDisplay[player.id] === undefined) nextDisplay[player.id] = previous
      }
      lastActualHp.set(player.id, player.hp)
    }
    displayHp.value = nextDisplay
  },
  { immediate: true },
)
const opponents = computed(() => players.value.filter((p) => p.id !== myName.value))
/** 右栏只展示当前选中的敌人；id 失效时自动回退到首位，便于以后扩展多人视角。 */
const selectedEnemy = computed(
  () => opponents.value.find((p) => p.id === selectedEnemyId.value) ?? opponents.value[0] ?? null,
)
const mySelectedHeroId = computed(() =>
  room.value?.seats.find((s) => s.name === myName.value)?.heroId ??
  self.value?.heroId ?? null,
)
const myHero = computed(() => snapshot.value?.heroes.find((h) => h.id === mySelectedHeroId.value) ?? null)
const mySkills = computed(() => myHero.value?.skills ?? [])
const selectedSkill = computed(() => mySkills.value.find((s) => s.id === selectedSkillId.value) ?? null)
const currentPlayer = computed(() => {
  const state = gameState.value
  if (!state) return null
  return state.players[state.currentPlayerId] ?? null
})
const currentPlayerName = computed(() => currentPlayer.value?.name ?? gameState.value?.currentPlayerId ?? '—')
const isMyTurn = computed(() =>
  connected.value &&
  gameState.value?.phase !== 'GAME_OVER' &&
  gameState.value?.currentPlayerId === myName.value,
)
const canRoll = computed(() => isMyTurn.value && gameState.value?.phase === 'ATTACK_ROLL')
const canReroll = computed(() => canRoll.value && !!dice.value && dice.value.rerollsLeft > 0)
const canDeclareSkill = computed(() => isMyTurn.value && !!dice.value && !!targetId.value)

/** 骰面是否满足技能需求。diceNeeds 由后端按 requiredPattern 转换而来。 */
function diceNeedsMet(skill: ThroneSkillOption): boolean {
  const needs = skill.diceNeeds ?? []
  if (!needs.length) return true
  const faces = dice.value?.faces ?? []
  return needs.every((need) => {
    // ALL_DIFFERENT/STRAIGHT 在后端用伪花色下发，前端无法从花色列表精确判定，交给服务端校验
    if (need.faceName === '不同骰面' || need.faceName === '连续骰面') return true
    const actual = faces.filter((f) => f === need.faceName).length
    return need.atLeast ? actual >= need.count : actual === need.count
  })
}

function skillUsable(skill: ThroneSkillOption): boolean {
  return canDeclareSkill.value && diceNeedsMet(skill)
}

function cardUsable(card: ThroneCard): boolean {
  return isMyTurn.value && card.cpCost <= (self.value?.cp ?? 0)
}

const phaseLabel = computed(() => {
  const labels: Record<string, string> = {
    UPKEEP: '维持', INCOME: '收入', MAIN_1: '主阶段 1', ATTACK_ROLL: '进攻投掷',
    DEFENSE: '防御', MAIN_2: '主阶段 2', DISCARD: '弃牌', GAME_OVER: '对局结束',
  }
  return labels[gameState.value?.phase ?? ''] ?? '等待开始'
})
const phaseIndex = computed(() => PHASE_STEPS.findIndex((s) => s.key === gameState.value?.phase))

// 骰子刷新时同步保留标记；新投掷后服务端给出的 keptDice 全 false，本地选择自然清空
watch(
  () => dice.value?.values.join(',') ?? '',
  () => { keptDice.value = [...(dice.value?.keptDice ?? [])] },
  { immediate: true },
)

// 目标列表变化（有人出局/加入）时自动补齐有效目标，避免技能按钮一直不可用
watch(
  () => opponents.value.map((p) => p.id).join(','),
  (ids) => {
    const list = ids ? ids.split(',') : []
    if (!list.includes(targetId.value)) targetId.value = list[0] ?? ''
  },
)

// 目标/骰面/token 变化时重算预估；失去行动权时清掉未释放的选中态
watch(
  [selectedSkillId, targetId, () => dice.value?.faces.join(',') ?? '',
    () => self.value?.tokens.map((t) => `${t.type}:${t.stacks}`).join(',') ?? ''],
  () => {
    if (!isMyTurn.value) {
      cancelSkill()
      return
    }
    requestSkillPreview()
  },
)

function selectEnemy(playerId: string): void {
  selectedEnemyId.value = playerId
}

function selectHero(heroId: string): void {
  if (!send({ type: 'SELECT_HERO', payload: { heroId } })) return
  // 广播回包会更新座位，这里先本地回显，避免点击后短暂看不到选中态
  const current = room.value
  if (!current) return
  room.value = {
    ...current,
    seats: current.seats.map((s) => (s.name === myName.value ? { ...s, heroId } : s)),
  }
}

function startGame(): void {
  send({ type: 'START_GAME', payload: {} })
}

function roll(): void {
  if (canRoll.value) send({ type: 'ROLL_DICE', payload: {} })
}

function toggleKeep(index: number): void {
  if (!canReroll.value) return
  keptDice.value = keptDice.value.map((v, i) => (i === index ? !v : v))
}

function reroll(): void {
  if (!canReroll.value || !dice.value) return
  const kept = dice.value.values.map((_, i) => !!keptDice.value[i])
  send({ type: 'ROLL_DICE', payload: { kept } })
}

function tokenEnabled(token: ThroneSkillPreview['tokens'][number]): boolean {
  return tokenChoices.value[token.key] ?? token.applied
}

function toggleToken(token: ThroneSkillPreview['tokens'][number]): void {
  tokenChoices.value = { ...tokenChoices.value, [token.key]: !tokenEnabled(token) }
  requestSkillPreview()
}

function skillOptions() {
  return {
    consumeToken: tokenChoices.value.consume ?? true,
    conditionalToken: tokenChoices.value.conditional ?? true,
  }
}

function requestSkillPreview(): void {
  if (!selectedSkillId.value || !targetId.value || !canDeclareSkill.value) return
  send({
    type: 'PREVIEW_SKILL',
    payload: { skillId: selectedSkillId.value, targetId: targetId.value, options: skillOptions() },
  })
}

/** 第一次点击只选中技能并拉取预估，不直接释放。 */
function selectSkill(skillId: string): void {
  const skill = mySkills.value.find((s) => s.id === skillId)
  if (!skill || !skillUsable(skill)) return
  selectedSkillId.value = skillId
  skillPreview.value = null
  tokenChoices.value = {}
}

function cancelSkill(): void {
  selectedSkillId.value = ''
  skillPreview.value = null
  tokenChoices.value = {}
}

async function releaseSkill(): Promise<void> {
  const skill = selectedSkill.value
  if (!skill || !skillUsable(skill)) return
  const preview = skillPreview.value
  const activeTokens = (preview?.tokens ?? []).filter((t) => tokenEnabled(t))
  if (activeTokens.length) {
    const damage = preview ? `${preview.damageMin}~${preview.damageMax}` : '—'
    try {
      await ElMessageBox.confirm(
        `即将释放【${skill.name}】\n预计伤害：${damage}　回复：${preview?.heal ?? 0}\n生效指示物：${activeTokens.map((t) => t.name).join('、')}`,
        '确认释放技能',
        { type: 'warning', confirmButtonText: '确认释放', cancelButtonText: '再想想' },
      )
    } catch {
      return
    }
  }
  const ok = send({
    type: 'DECLARE_SKILL',
    payload: {
      skillId: skill.id,
      targetId: targetId.value,
      options: skillOptions(),
    },
  })
  if (ok) cancelSkill()
}

function playCard(card: ThroneCard): void {
  if (!isMyTurn.value || card.cpCost > (self.value?.cp ?? 0)) return
  send({ type: 'PLAY_CARD', payload: { cardId: card.id, targetId: targetId.value || undefined } })
}

function discardCard(card: ThroneCard): void {
  if (!isMyTurn.value) return
  send({ type: 'DISCARD_CARD', payload: { cardId: card.id } })
}

function advance(): void {
  if (!isMyTurn.value) return
  send({ type: 'ADVANCE_PHASE', payload: {} })
}

function dissolveRoom(): void {
  ElMessageBox.confirm('确定解散房间？所有玩家会返回大厅。', '解散房间', { type: 'warning' })
    .then(() => send({ type: 'DISSOLVE_ROOM', payload: {} }))
    .catch(() => {})
}

async function refresh(): Promise<void> {
  if (!roomId.value) return
  try {
    const data = await api.getRoom(roomId.value, myName.value)
    if (data.success && data.room) adoptRoom(data.room)
  } catch {
    ElMessage.error('刷新房间失败')
  }
}

async function takeSeat(seatNo: number): Promise<void> {
  const target = room.value?.seats.find((s) => s.seatNo === seatNo)
  if (target?.name && target.name !== myName.value) {
    ElMessage.warning('该座位已被占用')
    return
  }
  try {
    const data = await api.takeSeat(roomId.value, myName.value, seatNo)
    if (data.success && data.room) adoptRoom(data.room)
    else ElMessage.error(data.error ?? '入座失败')
  } catch {
    ElMessage.error('入座失败')
  }
}

async function standUp(): Promise<void> {
  try {
    const data = await api.standUp(roomId.value, myName.value)
    if (data.success && data.room) adoptRoom(data.room)
    else ElMessage.error(data.error ?? '起身失败')
  } catch {
    ElMessage.error('起身失败')
  }
}

function backToLobby(): void {
  router.push('/lobby')
}

async function copyRoomId(): Promise<void> {
  const ok = await copyText(roomId.value)
  ElMessage[ok ? 'success' : 'warning'](ok ? '房间号已复制' : '复制失败，请手动复制')
}
</script>

<template>
  <div class="throne-room">
    <!-- 页眉：与其他在线游戏同构的三段式（左=房间号/复制，中=连接/轮次/规则/刷新，右=返回/大厅/解散） -->
    <header class="room-bar">
      <div class="bar-left">
        <span class="room-id">房间号：<strong>{{ room?.roomId ?? roomId ?? '...' }}</strong></span>
        <el-button size="small" @click="copyRoomId">复制</el-button>
      </div>
      <div class="bar-center">
        <span class="conn">
          <i class="dot" :class="{ on: connected }"></i>{{ connected ? '已连接' : '重连中' }}
        </span>
        <span class="round-info">第 {{ gameState?.roundNumber ?? '—' }} 轮</span>
        <span class="round-info">{{ inGame ? phaseLabel : '等待中' }}</span>
        <el-button size="small" plain @click="router.push('/rules/diceThrone')">规则</el-button>
        <el-button size="small" plain @click="refresh">刷新</el-button>
      </div>
      <div class="bar-right">
        <el-button size="small" plain @click="goBackOrLobby(router)">返回</el-button>
        <el-button size="small" plain @click="backToLobby">回到大厅</el-button>
        <el-button v-if="isHost" size="small" type="danger" plain @click="dissolveRoom">解散</el-button>
      </div>
    </header>

    <!-- 行动阶段流程：页眉下单独一行，当前阶段高亮，已过阶段淡化 -->
    <div v-if="inGame" class="phase-flow">
      <span class="flow-title">行动流程</span>
      <ol class="flow-steps">
        <li
          v-for="(step, i) in PHASE_STEPS"
          :key="step.key"
          class="flow-step"
          :class="{ current: gameState?.phase === step.key, passed: phaseIndex > i }"
        >
          <span class="flow-no">{{ i + 1 }}</span>
          <span>{{ step.label }}</span>
        </li>
      </ol>
      <span class="flow-now">当前：{{ phaseLabel }}</span>
    </div>

    <div v-if="replacedNotice" class="banner">
      已在其他标签页打开同一房间，本页停止重连。
      <button type="button" class="link" @click="router.go(0)">重新进入</button>
    </div>
    <div v-if="notice" class="notice-bar">{{ notice }}</div>

    <!-- 等待区：座位卡 + 英雄选择 -->
    <div v-if="room && !inGame" class="waiting">
      <section class="panel">
        <h2>骰子王座 · 等待开局</h2>
        <p class="hint">2-4 人 · 点击空位入座并选英雄 · 全部选好后由房主开局</p>
        <div class="seat-grid">
          <button
            v-for="seat in room.seats"
            :key="seat.seatNo"
            type="button"
            class="seat-card"
            :class="{
              occupied: !!seat.name,
              mine: seat.name === myName,
              free: !seat.name,
            }"
            @click="seat.name === myName ? standUp() : takeSeat(seat.seatNo)"
          >
            <div class="seat-no">{{ seat.seatNo }} 号位</div>
          <template v-if="seat.name">
            <div class="seat-player">
              {{ seat.name }}
              <span v-if="seat.name === room.hostName" class="host-badge">房主</span>
              <span v-if="seat.afk" class="afk-tag">💤 待机</span>
            </div>
            <div class="seat-conn" :class="seat.online ? 'on' : 'off'">
              {{ seat.online ? '在线' : '离线' }}
            </div>
            <div v-if="seat.name === myName" class="seat-tip">点击起身</div>
          </template>
          <template v-else>
            <div class="seat-player">空位</div>
            <div class="seat-conn">点击入座</div>
          </template>
          <!-- 特有机制：入座后选英雄 -->
          <div v-if="seat.heroId" class="seat-hero" :style="{ '--hero': heroMeta(seat.heroId).color }">
            <span class="hero-badge">{{ heroMeta(seat.heroId).icon }}</span>
            {{ heroName(seat.heroId) }}
          </div>
          </button>
        </div>

        <h3 class="sub-title">选择英雄</h3>
        <div class="hero-grid">
          <button
            v-for="hero in snapshot?.heroes ?? []"
            :key="hero.id"
            type="button"
            class="hero-card"
            :class="{ picked: mySelectedHeroId === hero.id, locked: !mySeat }"
            :style="{ '--hero': heroMeta(hero.id).color }"
            @click="selectHero(hero.id)"
          >
            <span class="hero-icon">
              <img v-if="heroMeta(hero.id).avatar" :src="heroMeta(hero.id).avatar" :alt="hero.name" />
              <template v-else>{{ heroMeta(hero.id).icon }}</template>
            </span>
            <strong>{{ hero.name }}</strong>
            <span class="hero-desc">{{ hero.description }}</span>
            <span class="hero-skills">{{ hero.skills.length }} 个技能 · {{ hero.skills.map(skillNeedText).filter(Boolean).join(' / ') }}</span>
          </button>
        </div>
        <div class="waiting-ops">
          <button v-if="isHost" type="button" class="primary" :disabled="!allReady" @click="startGame">
            开始对局（至少 2 人）
          </button>
          <p v-else class="hint">等待房主 {{ room.hostName }} 开局</p>
          <span v-if="isHost && !allReady" class="hint">所有已入座玩家都需选好英雄</span>
        </div>
      </section>

      <section class="panel">
        <h2>一句话规则</h2>
        <p class="rule-text">
          每名英雄有专属骰面与技能。轮到你时在进攻投掷阶段掷 5 骰，可保留部分骰子重投 2 次，
          用骰面组合声明技能攻击目标；手牌可在自己的回合使用或弃牌换 CP。
          最后一名存活者获胜，同归于尽则并列获胜。
        </p>
      </section>
    </div>

    <!-- 对局区：左=我的英雄面板，中=主操作，右=敌方英雄面板与聊天播报 -->
    <div v-else-if="snapshot" class="room-body in-game">
      <aside class="side-rail">
        <section class="rail-card hero-face-card" :style="{ '--hero': heroMeta(mySelectedHeroId).color }">
          <div class="hfc-head">
            <span class="hfc-portrait">
              <img v-if="heroMeta(mySelectedHeroId).avatar" :src="heroMeta(mySelectedHeroId).avatar" :alt="myHero?.name ?? '我的英雄'" />
              <template v-else>{{ heroMeta(mySelectedHeroId).icon }}</template>
            </span>
            <div class="hfc-title">
              <strong>{{ myHero?.name ?? heroName(mySelectedHeroId) }}</strong>
              <small>你的英雄 · {{ mySeat ?? '—' }}号位</small>
            </div>
            <span v-if="isMyTurn" class="turn-badge">行动中</span>
          </div>
          <div class="hfc-vitals">
            <div class="vital-row">
              <span>生命 HP</span>
              <strong>{{ hpValueOf(self?.id, self?.hp) ?? '—' }} / {{ self?.maxHp ?? '—' }}</strong>
            </div>
            <div class="hp-track">
              <i :style="{ width: hpPercent(hpValueOf(self?.id, self?.hp), self?.maxHp) }"></i>
              <span
                v-for="float in hpFloats[self?.id ?? ''] ?? []"
                :key="float.id"
                class="hp-float"
                :class="float.kind"
                :style="{ '--float-shift': `${float.offset}px` }"
              >{{ float.text }}</span>
            </div>
            <div class="vital-grid">
              <span>能量 <b>{{ self?.cp ?? '—' }} CP</b></span>
              <span>手牌 <b>{{ self?.handSize ?? '—' }}</b></span>
              <span>牌库 <b>{{ self?.deckSize ?? '—' }}</b></span>
            </div>
          </div>
          <div v-if="self?.tokens?.length" class="token-row">
            <span
              v-for="(t, i) in self.tokens"
              :key="i"
              class="token-chip"
              :class="tokenDebuff(mySelectedHeroId, t.type) ? 'debuff' : 'buff'"
              :style="{ '--token': tokenMeta(t.type).color }"
              :title="`${tokenName(t.type)} ×${t.stacks}：${tokenDescription(mySelectedHeroId, t.type)}`"
            >
              <span class="tc-icon">
                <img v-if="tokenIcon(t.type)" :src="tokenIcon(t.type)" :alt="tokenName(t.type)" />
                <template v-else>{{ tokenMeta(t.type).glyph }}</template>
              </span>
              <span class="tc-name">{{ tokenName(t.type) }}</span>
              <b class="tc-stack">×{{ t.stacks }}</b>
              <span class="token-tip">{{ tokenName(t.type)}} ×{{ t.stacks }}：{{ tokenDescription(mySelectedHeroId, t.type) }}</span>
            </span>
          </div>
          <div v-if="self?.upgrades?.length" class="hfc-upgrades">
            已升级：{{ upgradeNames(self.upgrades, mySelectedHeroId) }}
          </div>

          <button
            type="button"
            class="info-toggle"
            :aria-expanded="isPlayerExpanded('self')"
            @click="togglePlayerInfo('self')"
          >
            {{ isPlayerExpanded('self') ? '收起技能与骰面' : '展开技能与骰面' }}
            <span class="caret">{{ isPlayerExpanded('self') ? '▴' : '▾' }}</span>
          </button>
          <div v-if="isPlayerExpanded('self')" class="detail-expand">
            <div class="detail-title">技能</div>
            <ul class="skill-brief">
              <li v-for="skill in heroSkills(mySelectedHeroId)" :key="skill.id">
                <span class="level-badge" :title="`技能等级 ${skillLevel(skill.id, self?.upgrades)}`">
                  {{ skillLevel(skill.id, self?.upgrades) }}
                </span>
                <div class="skill-brief-head">
                  <strong>{{ skill.name }}</strong>
                  <span v-if="skillNeedText(skill)" class="need-chip">{{ skillNeedText(skill) }}</span>
                </div>
                <small>{{ skill.description }}</small>
              </li>
              <li v-if="!heroSkills(mySelectedHeroId).length" class="hint">未选择英雄</li>
            </ul>
            <div class="detail-title">专属骰面</div>
            <div class="dice-group-list">
              <div v-for="group in diceFaceGroups(mySelectedHeroId)" :key="group.name" class="dice-group">
                <span class="dg-icon">
                  <img v-if="dieArt(group.name)" :src="dieArt(group.name)" :alt="group.name" />
                  <template v-else>{{ group.icon ?? '◆' }}</template>
                </span>
                <div class="dg-body">
                  <strong>{{ group.name }}</strong>
                  <small>点数 {{ group.values.join(' / ') }}</small>
                </div>
                <span class="dg-count">×{{ group.count }}</span>
              </div>
              <p v-if="!diceFaceGroups(mySelectedHeroId).length" class="hint">暂无骰面信息</p>
            </div>
            <div class="detail-title">专属指示物</div>
            <div class="token-catalog">
              <div
                v-for="tok in heroTokens(mySelectedHeroId)"
                :key="tok.type"
                class="token-catalog-item"
                :class="tok.debuff ? 'debuff' : 'buff'"
                :style="{ '--token': tok.color }"
              >
                <span class="tc-icon">
                  <img v-if="tokenIcon(tok.type)" :src="tokenIcon(tok.type)" :alt="tok.name" />
                  <template v-else>{{ tok.glyph }}</template>
                </span>
                <div class="tc-body">
                  <strong>{{ tok.name }}</strong>
                  <small>{{ tok.description }}</small>
                </div>
              </div>
              <p v-if="!heroTokens(mySelectedHeroId).length" class="hint">暂无指示物信息</p>
            </div>
          </div>
        </section>
      </aside>

      <main class="game-main">
        <section class="panel status-bar">
          <div class="status-main">
            <strong>第 {{ gameState?.roundNumber ?? '—' }} 轮</strong>
            <span class="tag">{{ phaseLabel }}</span>
            <span class="tag">当前：{{ currentPlayerName }}</span>
            <span v-if="mySeat" class="tag">{{ mySeat }}号位</span>
            <button
              type="button"
              class="advance-btn"
              :disabled="!isMyTurn"
              title="只有当前回合玩家可以推进阶段"
              @click="advance"
            >推进阶段</button>
          </div>
          <p class="hint">
            {{ isMyTurn ? '轮到你行动：投骰、声明技能或使用手牌。'
              : `等待 ${currentPlayerName} 行动…` }}
          </p>
        </section>

        <section v-if="winnerNames.length" class="panel winner-bar">
          <strong>对局结束</strong>
          <span>{{ winnerNames.join('、') }} 获胜</span>
        </section>

        <section class="panel dice-panel">
          <h2>命运骰 <small>5 骰 · 最多重投 2 次</small></h2>
          <div v-if="dice" class="dice-row">
            <button
              v-for="(face, i) in dice.faces"
              :key="i"
              type="button"
              class="die"
              :class="{ kept: keptDice[i], selectable: canReroll }"
              :style="{ '--die': heroMeta(self?.heroId).color }"
              :disabled="!canReroll"
              @click="toggleKeep(i)"
              :title="`第 ${dice.values[i]} 点 · ${face}`"
            >
              <span class="die-face">
                <img v-if="dieArt(face)" :src="dieArt(face)" :alt="face" />
                <template v-else>{{ face }}</template>
              </span>
              <span class="die-value">{{ dice.values[i] }}</span>
            </button>
            <span class="reroll-left">剩余重投 {{ dice.rerollsLeft }} / {{ dice.maxRerolls }}</span>
          </div>
          <p v-else class="hint">尚未投掷。进入进攻投掷阶段后可以掷骰。</p>
          <div class="action-row">
            <button type="button" class="primary" :disabled="!canRoll" @click="roll">投掷骰子</button>
            <button type="button" :disabled="!canReroll" @click="reroll">保留所选并重投</button>
            <span v-if="!isMyTurn" class="hint">仅当前回合玩家可投掷</span>
          </div>
        </section>

        <section class="panel skill-panel">
          <h2>目标与技能 <small>先点击技能选中，再确认释放</small></h2>
          <div class="target-row">
            <label for="throne-target">攻击目标</label>
            <select id="throne-target" v-model="targetId" :disabled="!isMyTurn">
              <option value="">请选择对手</option>
              <option v-for="p in opponents" :key="p.id" :value="p.id">{{ p.name }}</option>
            </select>
            <span class="hint">已选：{{ opponents.find((p) => p.id === targetId)?.name ?? '无' }}</span>
          </div>
          <div class="skill-grid">
            <button
              v-for="skill in mySkills"
              :key="skill.id"
              type="button"
              class="skill-btn"
              :class="{ usable: skillUsable(skill), selected: selectedSkillId === skill.id }"
              :disabled="!skillUsable(skill)"
              :title="skillUsable(skill) ? '点击选中技能，查看预估后再释放' : '当前骰面或回合不满足'"
              @click="selectSkill(skill.id)"
            >
              <span class="level-badge" :title="`技能等级 ${skillLevel(skill.id, self?.upgrades)}`">
                {{ skillLevel(skill.id, self?.upgrades) }}
              </span>
              <div class="skill-btn-head">
                <strong>{{ skill.name }}</strong>
                <span v-if="skillNeedText(skill)" class="need-chip">{{ skillNeedText(skill) }}</span>
              </div>
              <small>{{ skill.description }}</small>
              <span v-if="selectedSkillId === skill.id" class="selected-tag">已选中</span>
            </button>
            <p v-if="!mySkills.length" class="hint">先在等待区选择英雄。</p>
          </div>

          <div v-if="selectedSkill" class="skill-preview">
            <div class="preview-head">
              <strong>【{{ selectedSkill.name }}】释放预估</strong>
              <span v-if="!skillPreview" class="hint">正在计算…</span>
              <button type="button" class="preview-cancel" @click="cancelSkill">取消选中</button>
            </div>
            <template v-if="skillPreview">
              <div class="preview-summary">
                <span>预计伤害 <b>{{ skillPreview.damageMin }}~{{ skillPreview.damageMax }}</b></span>
                <span>回复 <b>{{ skillPreview.heal }}</b> HP</span>
                <span class="hint">防御掷骰与附投骰为随机值</span>
              </div>
              <ul v-if="skillPreview.tokens.length" class="preview-tokens">
                <li v-for="token in skillPreview.tokens" :key="token.key" :class="{ off: !tokenEnabled(token) }">
                  <label v-if="token.optional">
                    <input
                      type="checkbox"
                      :checked="tokenEnabled(token)"
                      @change="toggleToken(token)"
                    />
                    <b>{{ token.name }}</b>
                  </label>
                  <span v-else><b>{{ token.name }}</b></span>
                  <span class="pt-detail">{{ token.detail }}</span>
                  <small class="pt-type">{{ token.type }} · ×{{ token.stacks }} · {{ token.description }}</small>
                </li>
              </ul>
              <p v-else class="hint">本次技能不触发额外指示物。</p>
              <p v-for="(note, i) in skillPreview.notes" :key="i" class="preview-note">{{ note }}</p>
              <div class="preview-actions">
                <button type="button" class="primary" :disabled="!skillUsable(selectedSkill)" @click="releaseSkill">
                  释放技能
                </button>
                <span class="hint">含可选指示物时会再次确认</span>
              </div>
            </template>
          </div>
        </section>

        <section class="panel hand-panel">
          <h2>我的手牌 <small>CP {{ self?.cp ?? 0 }} · 牌库 {{ self?.deckSize ?? 0 }} · 弃牌 {{ self?.discardSize ?? 0 }}</small></h2>
          <div class="hand-grid">
            <div
              v-for="card in self?.hand ?? []"
              :key="card.id"
              class="hand-card"
              :class="{ unaffordable: card.cpCost > (self?.cp ?? 0), usable: cardUsable(card) }"
            >
              <span class="hc-type">{{ card.type === 'UPGRADE' ? '升级' : '行动' }}</span>
              <strong>{{ card.name }}</strong>
              <small>{{ card.description }}</small>
              <div class="hc-actions">
                <button type="button" :disabled="!cardUsable(card)" @click="playCard(card)">
                  使用 · {{ card.cpCost }} CP
                </button>
                <button type="button" :disabled="!isMyTurn" @click="discardCard(card)">弃牌 +1CP</button>
              </div>
            </div>
          </div>
          <p v-if="!self?.hand?.length" class="hint">暂无手牌。</p>
        </section>
      </main>

      <aside class="right-rail">
        <section class="panel enemy-panel">
          <h2>敌方英雄 <small>{{ opponents.length }} 名</small></h2>
          <!-- 敌人切换入口：当前只展示选中者的完整面板，后续可直接扩展到更多敌人视角 -->
          <div v-if="opponents.length" class="enemy-tabs" role="tablist" aria-label="切换敌方英雄">
            <button
              v-for="p in opponents"
              :key="p.id"
              type="button"
              class="enemy-tab"
              :class="{ active: p.id === selectedEnemy?.id, down: p.hp <= 0 }"
              role="tab"
              :aria-selected="p.id === selectedEnemy?.id"
              @click="selectEnemy(p.id)"
            >
              <img v-if="heroMeta(p.heroId).avatar" :src="heroMeta(p.heroId).avatar" :alt="p.name" />
              <span>{{ p.name }}</span>
            </button>
          </div>
          <div class="enemy-list">
            <article
              v-if="selectedEnemy"
              :key="selectedEnemy.id"
              class="hero-face-card enemy-card"
              :class="{ active: selectedEnemy.id === gameState?.currentPlayerId, down: selectedEnemy.hp <= 0 }"
              :style="{ '--hero': heroMeta(selectedEnemy.heroId).color }"
            >
              <div class="hfc-head">
                <span class="hfc-portrait">
                  <img v-if="heroMeta(selectedEnemy.heroId).avatar" :src="heroMeta(selectedEnemy.heroId).avatar" :alt="heroName(selectedEnemy.heroId)" />
                  <template v-else>{{ heroMeta(selectedEnemy.heroId).icon }}</template>
                </span>
                <div class="hfc-title">
                  <strong>{{ selectedEnemy.name }}</strong>
                  <small>{{ heroName(selectedEnemy.heroId) }}</small>
                </div>
                <span v-if="selectedEnemy.id === gameState?.currentPlayerId" class="turn-badge">行动中</span>
              </div>
              <div class="hfc-vitals">
                <div class="vital-row">
                  <span>生命 HP</span>
                  <strong>{{ hpValueOf(selectedEnemy.id, selectedEnemy.hp) ?? '—' }} / {{ selectedEnemy.maxHp }}</strong>
                </div>
                <div class="hp-track">
                  <i :style="{ width: hpPercent(hpValueOf(selectedEnemy.id, selectedEnemy.hp), selectedEnemy.maxHp) }"></i>
                  <span
                    v-for="float in hpFloats[selectedEnemy.id] ?? []"
                    :key="float.id"
                    class="hp-float"
                    :class="float.kind"
                    :style="{ '--float-shift': `${float.offset}px` }"
                  >{{ float.text }}</span>
                </div>
                <div class="vital-grid">
                  <span>能量 <b>{{ selectedEnemy.cp }} CP</b></span>
                  <span>手牌 <b>{{ selectedEnemy.handSize }}</b></span>
                  <span>牌库 <b>{{ selectedEnemy.deckSize }}</b></span>
                </div>
              </div>
              <div v-if="selectedEnemy.tokens.length" class="token-row">
                <span
                  v-for="(t, i) in selectedEnemy.tokens"
                  :key="i"
                  class="token-chip"
                  :class="tokenDebuff(selectedEnemy.heroId, t.type) ? 'debuff' : 'buff'"
                  :style="{ '--token': tokenMeta(t.type).color }"
                  :title="`${tokenName(t.type)} ×${t.stacks}：${tokenDescription(selectedEnemy.heroId, t.type)}`"
                >
                  <span class="tc-icon">
                    <img v-if="tokenIcon(t.type)" :src="tokenIcon(t.type)" :alt="tokenName(t.type)" />
                    <template v-else>{{ tokenMeta(t.type).glyph }}</template>
                  </span>
                  <span class="tc-name">{{ tokenName(t.type) }}</span>
                  <b class="tc-stack">×{{ t.stacks }}</b>
                  <span class="token-tip">{{ tokenName(t.type) }} ×{{ t.stacks }}：{{ tokenDescription(selectedEnemy.heroId, t.type) }}</span>
                </span>
              </div>
              <div v-if="selectedEnemy.upgrades.length" class="hfc-upgrades">
                已升级：{{ upgradeNames(selectedEnemy.upgrades, selectedEnemy.heroId) }}
              </div>
              <div v-if="selectedEnemy.disconnected" class="pc-away">离线托管</div>

              <button
                type="button"
                class="info-toggle"
                :aria-expanded="isPlayerExpanded(selectedEnemy.id)"
                @click="togglePlayerInfo(selectedEnemy.id)"
              >
                {{ isPlayerExpanded(selectedEnemy.id) ? '收起技能与骰面' : '展开技能与骰面' }}
                <span class="caret">{{ isPlayerExpanded(selectedEnemy.id) ? '▴' : '▾' }}</span>
              </button>
              <div v-if="isPlayerExpanded(selectedEnemy.id)" class="detail-expand">
                <div class="detail-title">技能</div>
                <ul class="skill-brief">
                  <li v-for="skill in heroSkills(selectedEnemy.heroId)" :key="skill.id">
                    <span class="level-badge" :title="`技能等级 ${skillLevel(skill.id, selectedEnemy.upgrades)}`">
                      {{ skillLevel(skill.id, selectedEnemy.upgrades) }}
                    </span>
                    <div class="skill-brief-head">
                      <strong>{{ skill.name }}</strong>
                      <span v-if="skillNeedText(skill)" class="need-chip">{{ skillNeedText(skill) }}</span>
                    </div>
                    <small>{{ skill.description }}</small>
                  </li>
                </ul>
                <div class="detail-title">专属骰面</div>
                <div class="dice-group-list">
                  <div v-for="group in diceFaceGroups(selectedEnemy.heroId)" :key="group.name" class="dice-group">
                    <span class="dg-icon">
                      <img v-if="dieArt(group.name)" :src="dieArt(group.name)" :alt="group.name" />
                      <template v-else>{{ group.icon ?? '◆' }}</template>
                    </span>
                    <div class="dg-body">
                      <strong>{{ group.name }}</strong>
                      <small>点数 {{ group.values.join(' / ') }}</small>
                    </div>
                    <span class="dg-count">×{{ group.count }}</span>
                  </div>
                </div>
                <div class="detail-title">专属指示物</div>
                <div class="token-catalog">
                  <div
                    v-for="tok in heroTokens(selectedEnemy.heroId)"
                    :key="tok.type"
                    class="token-catalog-item"
                    :class="tok.debuff ? 'debuff' : 'buff'"
                    :style="{ '--token': tok.color }"
                  >
                    <span class="tc-icon">
                      <img v-if="tokenIcon(tok.type)" :src="tokenIcon(tok.type)" :alt="tok.name" />
                      <template v-else>{{ tok.glyph }}</template>
                    </span>
                    <div class="tc-body">
                      <strong>{{ tok.name }}</strong>
                      <small>{{ tok.description }}</small>
                    </div>
                  </div>
                </div>
              </div>
            </article>
          </div>
          <p v-if="!opponents.length" class="hint">暂无对手</p>
        </section>

        <section class="panel chat-panel">
          <h2>玩家聊天</h2>
          <div ref="chatBox" class="chat-box">
            <div v-for="(msg, i) in chatMessages" :key="i" class="chat-msg">
              <span class="who" :class="msg.whoClass">{{ msg.who === 'system' ? '' : `${msg.who}：` }}</span>
              <span>{{ msg.text }}</span>
            </div>
            <div v-if="!chatMessages.length" class="hint">暂无消息</div>
          </div>
          <div class="chat-input">
            <input v-model="chatText" type="text" placeholder="说点什么…" maxlength="100" @keyup.enter="sendChat" />
            <button type="button" class="chat-send" :disabled="!chatText.trim()" @click="sendChat">发送</button>
          </div>
        </section>

        <section class="panel">
          <h2>行动播报</h2>
          <ul class="event-list">
            <li v-for="(log, i) in [...actionLogs].reverse()" :key="i">
              <span class="ev-who" :class="log.whoClass">{{ log.who === 'system' ? '系统' : log.who }}</span>
              {{ log.text }}
            </li>
            <li v-if="!actionLogs.length" class="hint">暂无播报</li>
          </ul>
        </section>
      </aside>
    </div>

    <div v-else class="loading">正在进入房间…</div>
  </div>
</template>

<style scoped lang="scss">
@use '../../styles/room' as room;

// 页眉、连接点、轮次标签、顶号提示条、待机标记复用公共 mixin
@include room.room-bar;
@include room.round-info;
@include room.conn-dot;
@include room.room-banner;
@include room.room-waiting;
@include room.afk-tag;

.throne-room {
  min-height: 100vh;
  padding: 20px 24px 40px;
  color: var(--ink);
}

.notice-bar {
  max-width: 1400px;
  margin: 0 auto 14px;
  padding: 8px 14px;
  border: 1px solid var(--accent-line);
  border-radius: 10px;
  background: var(--accent-soft);
  color: var(--ink);
  font-size: 13px;
}

/* 页眉下的行动阶段流程：单独一行 */
.phase-flow {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 12px;
  max-width: 1400px;
  margin: 0 auto 14px;
  padding: 9px 14px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-4);

  .flow-title {
    flex: none;
    padding-right: 12px;
    border-right: 1px solid var(--line);
    color: var(--muted);
    font-size: 12px;
    letter-spacing: 1px;
  }
  .flow-steps {
    display: flex;
    align-items: center;
    justify-content: center;
    flex: 0 1 auto;
    flex-wrap: wrap;
    gap: 6px;
    margin: 0;
    padding: 0;
    list-style: none;
  }
  .flow-step {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    padding: 4px 10px;
    border: 1px solid var(--line);
    border-radius: 999px;
    color: var(--muted);
    font-size: 12px;
    white-space: nowrap;

    & + &::before {
      content: '›';
      margin-right: 6px;
      color: var(--line);
    }
    .flow-no {
      display: grid;
      place-items: center;
      width: 16px;
      height: 16px;
      border-radius: 50%;
      background: var(--well-bg);
      font-size: 10px;
    }
    &.passed { color: var(--ink); }
    &.current {
      border-color: var(--color-primary);
      background: var(--accent-soft);
      color: var(--color-primary);
      font-weight: 700;

      .flow-no { background: var(--color-primary); color: #fff; }
    }
  }
  .flow-now { flex: none; color: var(--color-primary); font-size: 12px; }
}

.panel {
  padding: 18px 22px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-4);

  h2 {
    margin: 0 0 12px;
    font-family: var(--font-display);
    font-size: 20px;
    font-weight: 400;

    small { font-size: 12px; color: var(--muted); }
  }
}

.hint {
  margin: 0;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.7;
}

.rule-text {
  margin: 0;
  color: var(--ink);
  font-size: 14px;
  line-height: 1.9;
}

/* 技能骰型需求标签 */
.need-chip {
  display: inline-block;
  flex: none;
  padding: 2px 7px;
  border: 1px solid var(--accent-line);
  border-radius: 999px;
  background: var(--accent-soft);
  color: var(--color-primary);
  font-size: 10px;
  font-weight: 600;
  line-height: 1.5;
  white-space: nowrap;
}

/* 等待区 */
.waiting {
  max-width: 1080px;
}
.sub-title {
  margin: 20px 0 10px;
  font-size: 15px;
  color: var(--ink);
}
.seat-card {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 4px;
  align-items: center;
  min-height: 116px;
  width: 100%; background: var(--surface-1); color: var(--ink); font: inherit;
  &.mine { cursor: pointer; }
  .host-badge { display: inline-block; margin-left: 4px; padding: 1px 6px; border-radius: 8px; font-size: 10px; color: var(--color-primary); border: 1px solid var(--color-primary); vertical-align: middle; }
  .seat-tip { margin-top: 6px; font-size: 11px; color: var(--muted); }
}
.seat-hero {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-top: 4px;
  color: var(--hero);
  font-size: 12px;
}
.seat-act {
  margin-top: 4px;
  padding: 2px 8px;
  border: 1px dashed var(--line);
  border-radius: 6px;
  color: var(--muted);
  font-size: 11px;

  &:hover { color: var(--ink); border-color: var(--accent-hover); }
}
.hero-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(210px, 1fr));
  gap: 12px;
}
.hero-card {
  display: grid;
  grid-template-columns: 44px 1fr;
  grid-template-rows: auto auto auto;
  gap: 2px 12px;
  padding: 14px;
  border: 1px solid var(--line);
  border-left: 4px solid var(--hero);
  border-radius: 10px;
  background: transparent;
  color: var(--ink);
  text-align: left;
  font: inherit;
  cursor: pointer;
  transition: box-shadow 0.2s ease, transform 0.2s ease;

  &:hover { transform: translateY(-2px); box-shadow: var(--shadow-1); }
  &.picked { box-shadow: 0 0 0 2px var(--hero); }
  &.locked { opacity: 0.7; }
  strong { font-size: 15px; align-self: end; }
}
.hero-icon {
  grid-row: 1 / 4;
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  border-radius: 10px;
  background: var(--hero);
  color: #fff;
  font-family: var(--font-display);
  font-size: 20px;
  overflow: hidden;

  img { width: 100%; height: 100%; object-fit: cover; }
}
.hero-desc { grid-column: 2; font-size: 12px; color: var(--muted); line-height: 1.6; }
.hero-skills { grid-column: 2; font-size: 11px; color: var(--hero); line-height: 1.6; }
.waiting-ops .primary {
  font: inherit;
  font-size: 14px;
  color: #fff;
  background: var(--color-primary);
  border: 1px solid var(--color-primary);
  border-radius: var(--radius);
  padding: 9px 18px;
  cursor: pointer;

  &:disabled { opacity: 0.45; cursor: not-allowed; }
}

/* 对局区三栏：左=己方英雄，中=操作，右=敌方英雄与聊天 */
.room-body { display: grid; gap: 14px; }
.room-body.in-game {
  grid-template-columns: 250px minmax(0, 1fr) 300px;
  align-items: start;
  margin-left: -16px;

  @media (max-width: 1200px) {
    grid-template-columns: 250px minmax(0, 1fr);
    .right-rail { grid-column: 1 / -1; position: static; }
  }
  @media (max-width: 760px) { grid-template-columns: 1fr; margin-left: 0; }
}
.side-rail,
.game-main,
.right-rail {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
}
.side-rail {
  position: sticky;
  top: 12px;
  @media (max-width: 760px) { position: static; }
}
.right-rail {
  position: sticky;
  top: 12px;
}
.rail-card {
  padding: 14px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface-1);

  h3 { margin: 0 0 8px; font-size: 14px; }
}
.rail-eyebrow { color: var(--muted); font-size: 11px; }

/* 英雄面板：己方在左，敌方在右，共用同一套卡片 */
.hero-face-card {
  padding: 14px;
  border: 1px solid var(--line);
  border-top: 3px solid var(--hero);
  border-radius: 10px;
  background: var(--surface-2);

  &.active { box-shadow: 0 0 0 2px var(--color-primary); }
  &.down { opacity: 0.55; }
}
.hfc-head { display: flex; align-items: center; gap: 9px; }
.hfc-portrait {
  display: grid;
  place-items: center;
  flex: none;
  width: 40px;
  height: 40px;
  border: 1px solid var(--hero);
  border-radius: 10px;
  background: var(--hero);
  color: #fff;
  font-family: var(--font-display);
  font-size: 20px;
  overflow: hidden;

  img { width: 100%; height: 100%; object-fit: cover; }
}
.hfc-title {
  flex: 1;
  min-width: 0;
  strong { display: block; font-size: 14px; line-height: 1.3; }
  small { display: block; color: var(--muted); font-size: 11px; line-height: 1.5; }
}
.turn-badge {
  flex: none;
  padding: 2px 7px;
  border-radius: 999px;
  background: var(--color-primary);
  color: #fff;
  font-size: 10px;
}
.hfc-vitals { margin-top: 10px; }
.vital-row {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  span { color: var(--muted); }
}
.hp-track {
  position: relative;
  height: 7px;
  margin: 5px 0 8px;
  border-radius: 999px;
  background: var(--well-bg);

  i {
    display: block;
    height: 100%;
    max-width: 100%;
    border-radius: inherit;
    background: linear-gradient(90deg, var(--hero), var(--color-primary));
    transition: width 0.12s linear;
  }
}
/* 伤害/治疗飘字：数字先浮出，血条随后逐帧扣减 */
.hp-float {
  position: absolute;
  right: 0;
  bottom: 100%;
  z-index: 20;
  font-size: 15px;
  font-weight: 800;
  line-height: 1;
  pointer-events: none;
  text-shadow: 0 1px 3px var(--surface-1);

  &.damage { color: var(--danger); }
  &.heal { color: var(--ok); }
  animation: hp-float-up 1.1s ease-out forwards;
}
@keyframes hp-float-up {
  0% { opacity: 0; transform: translate(var(--float-shift), 8px) scale(0.8); }
  18% { opacity: 1; transform: translate(var(--float-shift), -3px) scale(1.15); }
  100% { opacity: 0; transform: translate(var(--float-shift), -26px) scale(1); }
}
.vital-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  font-size: 11px;
  color: var(--muted);
  b { color: var(--ink); }
}
.hfc-upgrades {
  margin-top: 6px;
  color: var(--muted);
  font-size: 11px;
}
.token-row {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 8px;
}
/* 状态 token：图标 + 中文名 + 层数，悬浮展示效果说明 */
.token-chip {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 7px 2px 3px;
  border: 1px solid var(--token);
  border-radius: 999px;
  background: var(--well-bg);
  font-size: 10px;
  color: var(--ink);
  cursor: help;

  .tc-icon {
    display: grid;
    place-items: center;
    flex: none;
    width: 16px;
    height: 16px;
    border-radius: 50%;
    background: var(--token);
    color: #fff;
    font-size: 9px;
    line-height: 1;
    overflow: hidden;
    img { width: 100%; height: 100%; object-fit: contain; }
  }
  .tc-name { font-weight: 600; }
  .tc-stack { color: var(--token); }
  &.debuff { border-style: dashed; }

  .token-tip {
    position: absolute;
    bottom: calc(100% + 6px);
    left: 0;
    z-index: 30;
    display: none;
    width: max-content;
    max-width: 220px;
    padding: 7px 10px;
    border: 1px solid var(--token);
    border-radius: 8px;
    background: var(--surface-3);
    color: var(--ink);
    font-size: 11px;
    font-weight: 400;
    line-height: 1.6;
    box-shadow: var(--shadow-2);
    white-space: normal;
    pointer-events: none;
  }
  &:hover .token-tip { display: block; }
}
.pc-away { margin-top: 6px; color: var(--danger); font-size: 11px; }

.level-badge {
  position: absolute;
  top: 6px;
  right: 8px;
  z-index: 2;
  min-width: 20px;
  padding: 1px 5px;
  border: 1px solid var(--color-primary);
  border-radius: 999px;
  background: var(--accent-soft);
  color: var(--color-primary);
  font-size: 10px;
  font-weight: 800;
  line-height: 1.4;
  text-align: center;
}
.skill-brief {
  margin: 0;
  padding: 0;
  list-style: none;

  li { position: relative; padding: 6px 34px 6px 0; border-top: 1px dashed var(--line); }
  .skill-brief-head { display: flex; align-items: center; flex-wrap: wrap; gap: 5px; }
  strong { font-size: 12px; }
  small { display: block; margin-top: 2px; font-size: 11px; color: var(--muted); line-height: 1.5; }
}

.status-bar .status-main { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; font-size: 16px; }
.advance-btn {
  margin-left: auto;
  align-self: center;
  flex: none;
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.5px;
  padding: 6px 16px;
  border: 1px solid var(--advance);
  border-radius: 8px;
  background: var(--advance);
  color: var(--advance-ink);
  cursor: pointer;
  transition: filter 0.2s var(--ease);

  &:hover:not(:disabled) { filter: brightness(1.12); }
  &:disabled { opacity: 0.4; cursor: not-allowed; }
}
.tag {
  padding: 3px 10px;
  border-radius: 999px;
  background: var(--accent-soft);
  color: var(--color-primary);
  font-size: 12px;
}
.winner-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  border-color: var(--color-primary);
  background: var(--accent-soft);
  strong { font-size: 16px; color: var(--color-primary); }
}

/* 敌方英雄切换标签 */
.enemy-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 10px;
}
.enemy-tab {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 9px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: transparent;
  color: var(--muted);
  font: inherit;
  font-size: 11px;
  cursor: pointer;

  img { width: 18px; height: 18px; border-radius: 50%; object-fit: cover; }
  &:hover { border-color: var(--accent-hover); color: var(--ink); }
  &.active {
    border-color: var(--color-primary);
    background: var(--accent-soft);
    color: var(--color-primary);
    font-weight: 700;
  }
  &.down { opacity: 0.5; }
}
.enemy-list { display: flex; flex-direction: column; gap: 10px; }

/* 玩家面板向下展开的技能与骰面详情 */
.info-toggle {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  margin-top: 10px;
  padding: 6px 10px;
  border: 1px dashed var(--line);
  border-radius: 8px;
  background: transparent;
  color: var(--muted);
  font: inherit;
  font-size: 11px;
  cursor: pointer;

  &:hover { border-color: var(--accent-hover); color: var(--ink); }
  .caret { font-size: 13px; line-height: 1; }
}
.detail-expand {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed var(--line);
}
.detail-title {
  margin: 6px 0 4px;
  color: var(--color-primary);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.5px;
}
.dice-group-list { display: flex; flex-direction: column; gap: 5px; }
.dice-group {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 4px 6px;
  border: 1px solid var(--line);
  border-radius: 7px;
  background: var(--surface-1);

  .dg-icon {
    display: grid;
    place-items: center;
    flex: none;
    width: 22px;
    height: 22px;
    border-radius: 50%;
    background: var(--well-bg);
    font-size: 12px;
    overflow: hidden;
    img { width: 100%; height: 100%; object-fit: contain; }
  }
  .dg-body { flex: 1; min-width: 0;
    strong { display: block; font-size: 11px; line-height: 1.3; }
    small { display: block; color: var(--muted); font-size: 10px; line-height: 1.4; }
  }
  .dg-count { flex: none; color: var(--color-primary); font-size: 12px; font-weight: 700; }
}

/* 英雄专属指示物目录：常驻展示该英雄拥有哪些 token 及效果 */
.token-catalog { display: flex; flex-direction: column; gap: 5px; }
.token-catalog-item {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  padding: 5px 7px;
  border: 1px solid var(--line);
  border-left: 3px solid var(--token);
  border-radius: 7px;
  background: var(--surface-1);

  .tc-icon {
    display: grid;
    place-items: center;
    flex: none;
    width: 20px;
    height: 20px;
    border-radius: 50%;
    background: var(--token);
    color: #fff;
    font-size: 10px;
    overflow: hidden;
    img { width: 100%; height: 100%; object-fit: contain; }
  }
  .tc-body {
    min-width: 0;
    strong { display: block; font-size: 11px; line-height: 1.3; }
    small { display: block; margin-top: 2px; color: var(--muted); font-size: 10px; line-height: 1.5; }
  }
}

.dice-row { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-bottom: 12px; }
.die {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  width: 48px;
  height: 56px;
  border: 1px solid var(--line);
  border-top: 3px solid var(--die);
  border-radius: 8px;
  background: var(--surface-1);
  color: var(--ink);
  font: inherit;
  cursor: default;

  &.selectable { cursor: pointer; &:hover { border-color: var(--color-primary); } }
  &.kept { box-shadow: 0 0 0 2px var(--color-primary); background: var(--accent-soft); }
}
.die-face {
  font-size: 11px;
  color: var(--muted);

  img { width: 32px; height: 32px; object-fit: contain; border-radius: 50%; }
}
.die-value { font-size: 18px; font-weight: 700; }
.reroll-left { font-size: 12px; color: var(--muted); }
.action-row { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; }
.action-row .primary,
.chat-send {
  font: inherit;
  font-size: 13px;
  color: #fff;
  background: var(--color-primary);
  border: 1px solid var(--color-primary);
  border-radius: var(--radius);
  padding: 7px 14px;
  cursor: pointer;
  &:disabled { opacity: 0.45; cursor: not-allowed; }
}
.action-row > button:not(.primary) {
  font: inherit;
  font-size: 13px;
  padding: 7px 14px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: transparent;
  color: var(--ink);
  cursor: pointer;
  &:disabled { opacity: 0.45; cursor: not-allowed; }
}
.target-row { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin-bottom: 12px;
  label { font-size: 13px; }
  select {
    min-width: 150px;
    padding: 6px 10px;
    border: 1px solid var(--line);
    border-radius: 8px;
    background: var(--input-bg);
    color: var(--ink);
    font: inherit;
    font-size: 13px;
  }
}
.skill-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 10px; }
.skill-btn {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px 34px 10px 12px;
  border: 1px solid var(--line);
  border-left: 3px solid var(--color-primary);
  border-radius: 8px;
  background: transparent;
  color: var(--ink);
  text-align: left;
  font: inherit;
  cursor: pointer;

  .skill-btn-head { display: flex; align-items: center; flex-wrap: wrap; gap: 6px; }
  &:hover:not(:disabled) { background: var(--accent-soft); }
  &:disabled { opacity: 0.5; cursor: not-allowed; }
  &.usable {
    border-color: var(--ok);
    border-left-color: var(--ok);
    background: var(--ok-soft);
    box-shadow: inset 0 0 0 1px var(--ok);
    opacity: 1;
  }
  strong { font-size: 13px; }
  small { font-size: 11px; color: var(--muted); line-height: 1.5; }
  &.selected {
    border-color: var(--color-primary);
    box-shadow: inset 0 0 0 2px var(--color-primary);
    background: var(--accent-soft);
  }
  .selected-tag {
    align-self: flex-start;
    padding: 1px 7px;
    border-radius: 999px;
    background: var(--color-primary);
    color: #fff;
    font-size: 10px;
  }
}
.skill-preview {
  margin-top: 12px;
  padding: 10px 12px;
  border: 1px dashed var(--color-primary);
  border-radius: 8px;
  background: var(--surface-2);
}
.preview-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;

  strong { font-size: 13px; }
  .preview-cancel {
    margin-left: auto;
    font: inherit;
    font-size: 11px;
    padding: 2px 8px;
    border: 1px solid var(--line);
    border-radius: 999px;
    background: transparent;
    color: var(--muted);
    cursor: pointer;
  }
}
.preview-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 14px;
  margin-top: 8px;
  font-size: 12px;

  b { color: var(--color-primary); font-size: 14px; }
}
.preview-tokens {
  margin: 8px 0 0;
  padding: 0;
  list-style: none;

  li {
    display: grid;
    grid-template-columns: auto 1fr;
    gap: 2px 8px;
    padding: 5px 0;
    border-top: 1px dashed var(--line);
    font-size: 12px;

    label { display: inline-flex; align-items: center; gap: 5px; cursor: pointer; }
    .pt-detail { text-align: right; color: var(--ink); }
    .pt-type { grid-column: 1 / -1; color: var(--muted); font-size: 10px; }
    &.off { opacity: 0.5; }
  }
}
.preview-note { margin: 6px 0 0; font-size: 11px; color: var(--muted); }
.preview-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 10px;

  .primary {
    font: inherit;
    font-size: 13px;
    color: #fff;
    background: var(--color-primary);
    border: 1px solid var(--color-primary);
    border-radius: var(--radius);
    padding: 7px 16px;
    cursor: pointer;
    &:disabled { opacity: 0.45; cursor: not-allowed; }
  }
}
.hand-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: 10px; margin-bottom: 12px; }
.hand-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-height: 120px;
  padding: 10px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface-2);
  font-size: 12px;

  &.unaffordable { opacity: 0.65; }
  &.usable {
    border-color: var(--ok);
    box-shadow: inset 0 0 0 1px var(--ok);
    background: var(--ok-soft);
  }
  strong { font-size: 14px; }
  small { color: var(--muted); line-height: 1.5; flex: 1; }
}
.hc-type { align-self: flex-start; font-size: 10px; color: var(--color-primary); }
.hc-actions { display: flex; gap: 6px; flex-wrap: wrap; margin-top: 6px;
  button {
    font: inherit;
    font-size: 11px;
    padding: 4px 8px;
    border: 1px solid var(--line);
    border-radius: 6px;
    background: transparent;
    color: var(--ink);
    cursor: pointer;
    &:disabled { opacity: 0.45; cursor: not-allowed; }
    &:hover:not(:disabled) { border-color: var(--accent-hover); }
  }
}
/* 播报随内容自然伸展，由页面统一滚动，不再套固定高度的小滚动条 */
.event-list { margin: 0; padding: 0; list-style: none;
  li { padding: 3px 0; font-size: 12px; color: var(--muted); line-height: 1.6; }
}
.ev-who { color: var(--color-primary); font-weight: 600; margin-right: 4px; }

.chat-box {
  min-height: 80px;
  padding: 8px 10px;
  margin-bottom: 8px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--well-bg);
}
.chat-msg { margin-bottom: 6px; font-size: 12px; word-break: break-all; }
.who { font-weight: 600; margin-right: 4px; }
.who.system { color: var(--danger); }
.who.pc-0 { color: #d94f6a; }
.who.pc-1 { color: #3a86c8; }
.who.pc-2 { color: #3f9b62; }
.who.pc-3 { color: #b07ac1; }
.who.pc-4 { color: #c08a3b; }
.who.pc-5 { color: #47939c; }
.who.pc-6 { color: #8c6bd1; }
.who.pc-7 { color: #c4644d; }
.chat-input { display: flex; gap: 8px;
  input {
    flex: 1;
    min-width: 0;
    padding: 6px 10px;
    border: 1px solid var(--line);
    border-radius: 8px;
    background: var(--input-bg);
    color: var(--ink);
    font: inherit;
    font-size: 13px;
  }
}
.loading { max-width: 980px; margin: 80px auto; text-align: center; color: var(--muted); }
</style>
