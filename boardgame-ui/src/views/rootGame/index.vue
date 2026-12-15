<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import * as api from '@/api/root'
import type {
  RootActionPayload,
  RootCard,
  RootFactionCode,
  RootMovePieces,
  RootPiece,
  RootRanking,
  RootBuildingType,
  RootClearing,
  RootRoomInfo,
  RootSetupPayload,
  RootSetupStage,
  RootSnapshot,
  RootSnapshotPlayer,
} from '@/api/root'
import { useGameWebSocket } from '@/composables/useGameWebSocket'
import { useRoomEntry } from '@/composables/useRoomEntry'
import { copyText } from '@/utils/clipboard'
import { resolveMySeat } from '@/utils/halliSeat'
import { goBackOrLobby } from '@/utils/navigation'
import {
  CARDS,
  CLEARINGS,
  DAY_PHASES,
  MAP_VIEW_H,
  MAP_VIEW_W,
  PATH_LINKS,
  SUIT_META,
  mapX,
  nodePiecePos,
  nodeRuinPath,
  nodeSlotRect,
  scheduleOf,
  type DayPhaseKey,
} from '@/constants/rootBoard'
import { cardKindLabel, cardTranslation, panelGuide } from '@/constants/rootTranslations'

const router = useRouter()

const room = ref<RootRoomInfo | null>(null)
const snapshot = ref<RootSnapshot | null>(null)
const rankings = ref<RootRanking[]>([])
const myName = ref('')

const FACTION_META: Record<RootFactionCode, {
  name: string; en: string; color: string; icon: string; piece: string; desc: string; art: string
}> = {
  MARQUISE: { name: '猫侯爵', en: 'Marquise de Cat', color: '#d98c3f', icon: '🐈', piece: '工坊', desc: '建造与采集，工业扩张', art: '/art/root/faction/marquise.webp' },
  EYRIE: { name: '鹰王朝', en: 'Eyrie Dynasties', color: '#3f7fd9', icon: '🦅', piece: '巢穴', desc: '连携行动，声望飞涨', art: '/art/root/faction/eyrie.webp' },
  ALLIANCE: { name: '林地联盟', en: 'Woodland Alliance', color: '#4a9e4a', icon: '🐇', piece: '同情', desc: '煽动叛乱，根基扩张', art: '/art/root/faction/alliance.webp' },
  VAGABOND: { name: '流浪者', en: 'The Vagabond', color: '#c9a227', icon: '🦝', piece: '物品', desc: '探索遗迹，独行得分', art: '/art/root/faction/vagabond.webp' },
}

const PIECE_ICON: Record<string, string> = { WARRIOR: '♟️', BUILDING: '🏠', TOKEN: '🔸', RUIN: '🏛️' }

const SETUP_STAGE_LABEL: Record<RootSetupStage, string> = {
  CAT_KEEP: '猫 · 城堡',
  CAT_BUILDINGS: '猫 · 三类建筑',
  EYRIE_NEST: '鹰 · 鸟巢',
  CAT_WARRIORS: '猫 · 士兵布置',
  EYRIE_LEADER: '鹰 · 领袖与法令',
  ALLIANCE_SUPPORTERS: '联盟 · 民意',
  VAGABOND_IDENTITY: '游侠 · 身份',
  VAGABOND_PLACE: '游侠 · 安置',
  DRAW_HANDS: '起手牌',
  NONE: '已完成',
}

const BUILDING_LABEL: Record<RootBuildingType, string> = {
  KEEP: '城堡',
  RECRUITER: '征兵处',
  WORKSHOP: '工坊',
  SAWMILL: '锯木厂',
  NEST: '鸟巢',
  BASE: '基地',
}

/**
 * 白天行动按官方派系面板组织：第 1 行动固定锻造，第 2 行动是该派系的行动菜单。
 * implemented=false 的项是官方规则但引擎尚未实现，点击只给提示、不发包。
 */
interface DayActionItem {
  label: string
  hint: string
  /** 映射到引擎已有行动 */
  action?: RootActionPayload['action']
  /** 需要先在地图选点的行动模式 */
  mode?: 'MOVE' | 'BUILD' | 'BATTLE' | 'PLACE'
  implemented: boolean
}
interface DayActionChoice {
  step: string
  title: string
  items: DayActionItem[]
}
const CRAFT_ITEM: DayActionItem = { label: '锻造', hint: '弃同花色手牌 + 制作件，制作卡牌得分', action: 'CRAFT', implemented: true }
const DAY_ACTION_CHOICES: Record<RootFactionCode, DayActionChoice[]> = {
  MARQUISE: [
    { step: '1', title: '锻造', items: [CRAFT_ITEM] },
    { step: '2', title: '执行行动（可连用多个行动点）', items: [
      { label: '行军', hint: '沿道路移动棋子，可移动两步', mode: 'MOVE', implemented: true },
      { label: '建造', hint: '在己方统治的清空地支付木材建造', mode: 'BUILD', implemented: true },
      { label: '战斗', hint: '双 d12 对抗，攻击方取高骰', mode: 'BATTLE', implemented: true },
      { label: '加班', hint: '弃 1 张牌，在匹配花色的锯木场放 1 点木材（引擎未接入）', implemented: false },
      { label: '征兵', hint: '每回合一次，在每个征兵处各放 1 名士兵（引擎未接入）', implemented: false },
    ] },
  ],
  EYRIE: [
    { step: '1', title: '锻造', items: [CRAFT_ITEM] },
    { step: '2', title: '结算法令', items: [
      { label: '结算法令', hint: '按法令从左到右执行全部指令（引擎未接入）', implemented: false },
      { label: '搜刮', hint: '抽 1 张牌', action: 'GATHER', implemented: true },
      { label: '行军', hint: '沿道路移动棋子', mode: 'MOVE', implemented: true },
      { label: '战斗', hint: '双 d12 对抗', mode: 'BATTLE', implemented: true },
    ] },
  ],
  ALLIANCE: [
    { step: '1', title: '锻造', items: [CRAFT_ITEM] },
    { step: '2', title: '组织 / 军事行动', items: [
      { label: '布置同情', hint: '按同情轨花费民意，在清空地放同情标记', mode: 'PLACE', implemented: true },
      { label: '行军', hint: '戒严区进入需额外付 1 张民意牌', mode: 'MOVE', implemented: true },
      { label: '战斗', hint: '防守时自动取高骰（游击战）', mode: 'BATTLE', implemented: true },
    ] },
  ],
  VAGABOND: [
    { step: '1', title: '锻造', items: [CRAFT_ITEM] },
    { step: '2', title: '游侠行动（最多 2 次）', items: [
      { label: '移动', hint: '滑行最多 3 次，可穿越森林（引擎简化为行军）', mode: 'MOVE', implemented: true },
      { label: '战斗', hint: '用物品参与战斗', mode: 'BATTLE', implemented: true },
      { label: '探索遗迹', hint: '翻正遗迹卡获取物品（引擎未接入）', implemented: false },
    ] },
  ],
}
const DEFAULT_DAY_ACTION_CHOICES: DayActionChoice[] = [
  { step: '1', title: '锻造', items: [CRAFT_ITEM] },
  { step: '2', title: '通用行动', items: [
    { label: '搜刮', hint: '抽 1 张牌', action: 'GATHER', implemented: true },
    { label: '行军', hint: '沿道路移动棋子', mode: 'MOVE', implemented: true },
    { label: '建造', hint: '在己方统治的清空地建造', mode: 'BUILD', implemented: true },
    { label: '布置', hint: '放置士兵 / 同情', mode: 'PLACE', implemented: true },
    { label: '战斗', hint: '双 d12 对抗', mode: 'BATTLE', implemented: true },
  ] },
]
const myDayActions = computed<DayActionChoice[]>(() => {
  const code = myFaction.value?.factionCode
  return (code && DAY_ACTION_CHOICES[code]) || DEFAULT_DAY_ACTION_CHOICES
})

/** 中立广播会丢掉 mySeatNo：按名字反查 */
function adoptRoom(next: RootRoomInfo | null | undefined): void {
  if (!next) return
  room.value = {
    ...next,
    mySeatNo: resolveMySeat(next.seats, next.mySeatNo, myName.value, room.value?.mySeatNo ?? null),
  }
}

function syncMySeatFromSnapshot(): void {
  const snap = snapshot.value
  if (!snap || !room.value || room.value.mySeatNo !== null) return
  const mine = snap.players.find((p) => p.name === myName.value)?.seatNo
  if (mine !== undefined) room.value = { ...room.value, mySeatNo: mine }
}

function handleMessage(msg: { type?: string; playerName?: string; payload?: Record<string, any> }): void {
  const type = msg?.type
  const payload = msg?.payload ?? {}
  switch (type) {
    case 'PLAYER_JOINED':
    case 'SEAT_CHANGED':
      adoptRoom(payload.room as RootRoomInfo | null)
      if (payload.snapshot) snapshot.value = payload.snapshot as RootSnapshot
      break
    case 'GAME_START':
      adoptRoom(payload.room as RootRoomInfo | null)
      if (payload.snapshot) snapshot.value = payload.snapshot as RootSnapshot
      rankings.value = []
      selectedClearing.value = null
      break
    case 'STATE_SYNC':
      if (payload) {
        snapshot.value = payload as unknown as RootSnapshot
        syncMySeatFromSnapshot()
      }
      break
    case 'GAME_OVER':
      rankings.value = (payload.rankings ?? []) as RootRanking[]
      break
    case 'ACTION_REJECT':
      ElMessage.warning((payload.message as string) ?? '操作被拒绝')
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
  path: '/ws/root',
  roomId: () => room.value?.roomId,
  playerName: () => myName.value,
  onMessage: handleMessage,
})

useRoomEntry({
  gameKey: 'root',
  loginRedirect: (roomId) => `/root/${roomId}`,
  fetchRoom: api.getRoom,
  isValid: (data) => !!data.room,
  applyRoom: (data) => adoptRoom(data.room),
  playerName: myName,
  connect,
})

const roomId = computed(() => room.value?.roomId ?? '')
const mySeat = computed(() =>
  resolveMySeat(
    room.value?.seats,
    room.value?.mySeatNo,
    myName.value,
    snapshot.value?.players.find((p) => p.name === myName.value)?.seatNo ?? null,
  ),
)
const isHost = computed(() => !!room.value && room.value.hostName === myName.value)
const seatCount = computed(() => room.value?.seats.filter((s) => !!s.name).length ?? 0)
const inGame = computed(() => !!snapshot.value && snapshot.value.phase !== 'WAITING')

/** 开局布置：阶段、当前决策者与合法目标均由服务端快照驱动 */
const setup = computed(() => snapshot.value?.setup ?? null)
const inSetup = computed(() => snapshot.value?.phase === 'SETUP')
const isMySetupTurn = computed(() => inSetup.value && !!mySeat.value
  && setup.value?.actorSeatNo === mySeat.value)
const setupNeedsClearing = computed(() => !!setup.value && [
  'CAT_KEEP', 'CAT_BUILDINGS', 'EYRIE_NEST', 'VAGABOND_PLACE',
].includes(setup.value.stage))
const setupLegalClearings = computed(() => new Set(setup.value?.clearings ?? []))
const setupStageLabel = computed(() => (setup.value ? SETUP_STAGE_LABEL[setup.value.stage] : ''))
const setupActorName = computed(() => {
  const actor = setup.value?.actorSeatNo
  return snapshot.value?.players.find((p) => p.seatNo === actor)?.name ?? '其他玩家'
})
const setupBuilding = ref<RootBuildingType | null>(null)
watch(() => setup.value?.stage, () => { setupBuilding.value = null })

const currentPlayer = computed(() =>
  snapshot.value?.players.find((p) => p.seatNo === snapshot.value?.currentSeatNo) ?? null,
)
/** 服务端 step 是唯一真相：DAWN→黎明、DAY→白天、DUSK→夜晚 */
const dayPhase = computed<DayPhaseKey>(() => {
  if (snapshot.value?.step === 'DAWN') return 'DAWN'
  if (snapshot.value?.step === 'DUSK') return 'NIGHT'
  return 'DAY'
})
/** 黎明由服务端自动结算推进；仅夜晚仍需全员确认 */
const isConfirmPhase = computed(() => dayPhase.value === 'NIGHT')
const isMyTurn = computed(() => connected.value && snapshot.value?.phase === 'TURN'
  && dayPhase.value === 'DAY' && currentPlayer.value?.name === myName.value)

const playerBySeat = computed(() => {
  const map = new Map<number, RootSnapshotPlayer>()
  for (const p of snapshot.value?.players ?? []) map.set(p.seatNo, p)
  return map
})

const phaseMeta = computed(() => DAY_PHASES.find((p) => p.key === dayPhase.value)!)

/**
 * 黎明由服务端自动结算推进，无需确认；夜晚不再显示手动确认：进入阶段后本端自动确认一次。
 * 服务端仍以「全员确认」推进夜晚，因此每个在线客户端各自自动确认即可；按阶段键去重避免重复发送。
 */
const phaseKey = computed(() => [
  snapshot.value?.round, snapshot.value?.currentSeatNo, snapshot.value?.step,
].join('-'))
const autoConfirmedKey = ref('')
watch(phaseKey, (key) => {
  if (!isConfirmPhase.value || !connected.value || !mySeat.value) return
  if (autoConfirmedKey.value === key) return
  autoConfirmedKey.value = key
  send({ type: 'CONFIRM_PHASE', payload: {} })
})


const myFaction = computed(() => (mySeat.value ? playerBySeat.value.get(mySeat.value) : undefined))
const mySchedule = computed(() => scheduleOf(myFaction.value?.factionCode))

/** 派系被动技能：取官方角色面板 traits（如要塞 / 森林之主 / 义愤 / 敏捷） */
const FACTION_TRAIT_KEY: Record<RootFactionCode, string> = {
  MARQUISE: 'marquise-front',
  EYRIE: 'eyrie-front',
  ALLIANCE: 'alliance-front',
  VAGABOND: 'vagabond-a-front',
}
const myTraits = computed(() => {
  const code = myFaction.value?.factionCode
  if (!code) return []
  return panelGuide(FACTION_TRAIT_KEY[code])?.traits ?? []
})

/** 我在地图上的建筑按子类型汇总（用于底部派系建筑区） */
const myBuildings = computed<Record<string, number>>(() => {
  const out: Record<string, number> = {}
  for (const cell of boardCells.value) {
    for (const p of cell.live?.pieces ?? []) {
      if (p.seatNo === mySeat.value && p.kind === 'BUILDING' && p.subtype) {
        out[p.subtype] = (out[p.subtype] ?? 0) + p.count
      }
    }
  }
  return out
})
const buildingCount = (type: string): number => myBuildings.value[type] ?? 0

/** 底部派系区条目：按派系展示不同建筑/资源及其计分或消耗口径 */
const factionBoard = computed(() => {
  const code = myFaction.value?.factionCode
  const items: { label: string; value: string; hint: string }[] = []
  if (code === 'MARQUISE') {
    for (const [type, label] of [['SAWMILL', '锯木场'], ['WORKSHOP', '工坊'], ['RECRUITER', '征兵处']] as const) {
      const n = buildingCount(type)
      items.push({ label, value: `${n} 座`, hint: `同类第 n 座得 n 分 · 建造耗木材` })
    }
  } else if (code === 'EYRIE') {
    items.push({ label: '鸟巢', value: `${buildingCount('NEST')} 座`, hint: '黄昏按巢穴轨计分 · 用于制作' })
    items.push({ label: '法令区', value: `${mySchedule.value?.day.length ?? 0} 项`, hint: '白天从左到右执行法令行动' })
  } else if (code === 'ALLIANCE') {
    items.push({ label: '基地', value: `${buildingCount('BASE')} 座`, hint: '每座基地夜晚得 2 声望' })
    items.push({ label: '军官', value: `${myFaction.value?.tokens ?? 0} 名`, hint: '黄昏军事行动数上限' })
    items.push({ label: '民意', value: `${myFaction.value?.supporterCount ?? 0} 张`, hint: '用于传播同情 / 戒严进入' })
  } else if (code === 'VAGABOND') {
    items.push({ label: '任务', value: `${myFaction.value?.vagabondKey ? '已领取' : '未领取'}`, hint: '完成卡牌指定任务得分' })
    const items2 = myFaction.value?.craftPieces ?? {}
    const total = Object.values(items2).reduce((a, b) => a + b, 0)
    items.push({ label: '背包 / 道具', value: `${total} 件`, hint: '物品用于战斗与修复' })
  }
  return items
})

/** 双击手牌查看技能效果；优先用中文翻译表，其次回退到图鉴卡文 */
const activeCard = ref<RootCard | null>(null)
watch(() => snapshot.value?.myHand.map((c) => c.key).join('|'), (keys) => {
  if (activeCard.value && !keys?.split('|').includes(activeCard.value.key)) activeCard.value = null
})
function cardNameOf(card: RootCard): string {
  return cardTranslation(card.imageKey)?.name ?? card.name
}
function cardFallbackEffect(card: RootCard): string {
  return card.kind === 'DOMINANCE'
    ? '至少 10 VP 时可在白天激活；黎明达成控制条件即获胜。'
    : '制作后按卡面说明获得分数或物品；本平台简化引擎只结算 VP。'
}
function cardEffectOf(card: RootCard): string {
  const translated = cardTranslation(card.imageKey)?.text
  if (translated) return translated
  const digest = CARDS.find((c) => c.key === card.imageKey)?.text
  if (digest) return digest
  return cardFallbackEffect(card)
}
function showCardEffect(card: RootCard): void {
  activeCard.value = card
}

/** 悬浮译文：卡名 / 卡牌类型 / 效果 / 制作所需工坊费用 */
const hoverTip = ref<{ name: string; type: string; effect: string; workshopCost: string } | null>(null)
const hoverPos = ref({ x: 0, y: 0 })
function showHoverTip(event: MouseEvent, card: RootCard): void {
  const suitZh = SUIT_META[card.suit.toLowerCase()]?.zh ?? '对应花色'
  const available = snapshot.value?.players.find((p) => p.seatNo === mySeat.value)?.craftPieces?.[card.suit] ?? 0
  hoverTip.value = {
    name: cardTranslation(card.imageKey)?.name ?? card.name,
    type: cardKindLabel(card.kind),
    effect: cardEffectOf(card),
    workshopCost: card.craftCost > 0
      ? `${card.craftCost} 个${suitZh}制作件（当前 ${available}）`
      : '—',
  }
  hoverPos.value = { x: event.clientX, y: event.clientY }
}
function hideHoverTip(): void {
  hoverTip.value = null
}

function myPhaseLines(key: DayPhaseKey): string[] {
  return mySchedule.value?.[key.toLowerCase() as 'dawn' | 'day' | 'night'] ?? []
}

/** 棋盘：合并静态坐标与服务端下发的清空地状态 */
const boardCells = computed(() => CLEARINGS.map((c) => {
  const live = snapshot.value?.clearings.find((x) => x.id === c.id)
  return { ...c, live }
}))

/** 选中清空地的建筑子类型统计（后端已剔除 KEEP 标记） */
function buildingEntries(live: RootClearing | undefined): [string, number][] {
  return Object.entries(live?.buildingCounts ?? {}).filter(([, n]) => n > 0)
}

const clearingLines = computed(() => PATH_LINKS.map(([a, b]) => {
  const from = CLEARINGS.find((c) => c.id === a)!
  const to = CLEARINGS.find((c) => c.id === b)!
  return { id: `${a}-${b}`, x1: mapX(from.x), y1: from.y, x2: mapX(to.x), y2: to.y }
}))

const selectedClearing = ref<string | null>(null)
const selectedCard = ref<string | null>(null)
const actionMode = ref<'NONE' | 'MOVE' | 'BATTLE' | 'BUILD' | 'PLACE'>('NONE')

const selectedCell = computed(() => boardCells.value.find((c) => c.id === selectedClearing.value) ?? null)

/** 行军：先点起点再点终点；pieces 可指定一次搬运的任意棋子组合 */
const moveFrom = ref<string | null>(null)
const moveDraft = ref<RootMovePieces>({})
const moveBuildingType = ref<RootBuildingType | null>(null)
const moveSourceCell = computed(() =>
  boardCells.value.find((c) => c.id === (moveFrom.value ?? selectedClearing.value)) ?? null,
)
const moveSourcePieces = computed(() =>
  (moveSourceCell.value?.live?.pieces ?? []).filter((p) => p.seatNo === mySeat.value && p.count > 0),
)
const moveWarriors = computed(() => moveSourcePieces.value
  .filter((p) => p.kind === 'WARRIOR').reduce((n, p) => n + p.count, 0))
const moveTokens = computed(() => moveSourcePieces.value
  .filter((p) => p.kind === 'TOKEN').reduce((n, p) => n + p.count, 0))
const moveBuildings = computed(() => moveSourcePieces.value
  .filter((p) => p.kind === 'BUILDING').reduce((n, p) => n + p.count, 0))
const moveBuildingTypes = computed(() =>
  [...new Set(moveSourcePieces.value
    .filter((p) => p.kind === 'BUILDING' && p.subtype)
    .map((p) => p.subtype as RootBuildingType))],
)
const moveBuildingKey = computed(() => `BUILDING:${moveBuildingType.value ?? moveBuildingTypes.value[0] ?? ''}`)
watch(moveBuildingTypes, (types) => {
  if (!moveBuildingType.value || !types.includes(moveBuildingType.value)) {
    moveBuildingType.value = types[0] ?? null
  }
}, { immediate: true })
function bumpMovePiece(key: string, delta: number, max: number): void {
  const current = moveDraft.value[key] ?? 0
  moveDraft.value = { ...moveDraft.value, [key]: Math.max(0, Math.min(max, current + delta)) }
}
/** 目标清空地有 3 名以上敌方士兵时，联盟进入须支付 1 张民意牌 */
function enemyWarriorCount(cell: RootClearing | undefined): number {
  return (cell?.pieces ?? [])
    .filter((p) => p.kind === 'WARRIOR' && p.seatNo !== 0 && p.seatNo !== mySeat.value)
    .reduce((n, p) => n + p.count, 0)
}

function pieceStyle(piece: RootPiece): Record<string, string> {
  const seat = playerBySeat.value.get(piece.seatNo)
  return { '--pc': seat?.color ?? (piece.seatNo === 0 ? '#6b7280' : '#888') }
}

function selectClearing(cell: (typeof boardCells.value)[number]): void {
  if (inSetup.value) {
    chooseSetupClearing(cell.id)
    return
  }
  if (!isMyTurn.value) return
  if (actionMode.value === 'MOVE') {
    const from = moveFrom.value
    if (!from) {
      const mine = (cell.live?.pieces ?? []).some((p) => p.seatNo === mySeat.value && p.count > 0)
      if (!mine) { ElMessage.warning('起点清空地需要有自己的棋子'); return }
      moveFrom.value = cell.id
      selectedClearing.value = cell.id
      moveDraft.value = {}
      return
    }
    if (from === cell.id) {
      moveFrom.value = null
      selectedClearing.value = null
      return
    }
    const pieces: RootMovePieces = {}
    for (const [key, n] of Object.entries(moveDraft.value)) {
      if (n > 0) pieces[key] = n
    }
    sendAction({ action: 'MOVE', clearingId: from, targetClearingId: cell.id, pieces })
    moveFrom.value = null
    moveDraft.value = {}
    selectedClearing.value = null
    actionMode.value = 'NONE'
    return
  }
  if (actionMode.value === 'BATTLE'
      || actionMode.value === 'BUILD' || actionMode.value === 'PLACE') {
    sendAction({
      action: actionMode.value,
      clearingId: cell.id,
      ...(actionMode.value === 'BATTLE' && selectedClearing.value
        ? { targetClearingId: cell.id } : {}),
    })
    actionMode.value = 'NONE'
    selectedClearing.value = null
    return
  }
  selectedClearing.value = selectedClearing.value === cell.id ? null : cell.id
}

function setMode(mode: typeof actionMode.value): void {
  actionMode.value = actionMode.value === mode ? 'NONE' : mode
  moveFrom.value = null
  moveDraft.value = {}
  if (mode === 'NONE') selectedClearing.value = null
}

function sendSetup(payload: RootSetupPayload): void {
  if (!send({ type: 'SETUP_CHOICE', payload })) ElMessage.warning('连接断开，布置选择未发送')
}

function chooseSetupClearing(clearingId: string): void {
  if (!isMySetupTurn.value || !setupNeedsClearing.value) return
  if (!setupLegalClearings.value.has(clearingId)) return
  if (setup.value?.stage === 'CAT_BUILDINGS') {
    if (!setupBuilding.value) { ElMessage.warning('请先选择要放置的建筑'); return }
    sendSetup({ clearingId, buildingType: setupBuilding.value })
    setupBuilding.value = null
    return
  }
  sendSetup({ clearingId })
}

function chooseBuilding(type: RootBuildingType): void {
  if (!isMySetupTurn.value || setup.value?.stage !== 'CAT_BUILDINGS') return
  setupBuilding.value = setupBuilding.value === type ? null : type
}

function chooseLeader(key: string): void {
  if (!isMySetupTurn.value) return
  sendSetup({ leaderKey: key })
}

function chooseVagabond(key: string): void {
  if (!isMySetupTurn.value) return
  sendSetup({ vagabondKey: key })
}

function sendAction(payload: RootActionPayload): void {
  if (!send({ type: 'ACTION', payload })) ElMessage.warning('连接断开，操作未发送')
}

/** 派系白天行动入口：已接入的执行/切换模式，规则已列出但引擎未实现的给明确提示 */
function runDayAction(item: DayActionItem): void {
  if (!item.implemented) {
    ElMessage.info(`${item.label}：${item.hint}`)
    return
  }
  if (item.mode) {
    setMode(item.mode)
    return
  }
  if (item.action === 'CRAFT') { craft(); return }
  if (item.action === 'GATHER') { gather(); return }
  if (item.action === 'DOMINANCE') { dominance(); return }
}

function gather(): void {
  sendAction({ action: 'GATHER', ...(selectedClearing.value ? { clearingId: selectedClearing.value } : {}) })
}

function craft(): void {
  const key = selectedCard.value ?? snapshot.value?.myHand.find((c) => c.craftable)?.key
  if (!key) { ElMessage.warning('没有可制作的卡牌'); return }
  sendAction({ action: 'CRAFT', cardKey: key })
  selectedCard.value = null
}

function dominance(): void {
  const key = snapshot.value?.myHand.find((c) => c.kind === 'DOMINANCE')?.key
  if (!key) { ElMessage.warning('手牌中没有支配卡'); return }
  sendAction({ action: 'DOMINANCE', cardKey: key })
}

function battleBySeat(targetSeatNo: number): void {
  sendAction({ action: 'BATTLE', targetSeatNo })
}

function startGame(): void {
  send({ type: 'START_GAME', payload: {} })
}

function endTurn(): void {
  send({ type: 'END_TURN', payload: {} })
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

async function takeSeat(faction: RootFactionCode): Promise<void> {
  if (!myName.value) return
  const target = room.value?.seats.find((s) => s.factionCode === faction)
  if (target?.name && target.name !== myName.value) {
    ElMessage.warning('该派系已被占用')
    return
  }
  try {
    const data = await api.takeSeat(roomId.value, myName.value, faction)
    if (data.success && data.room) adoptRoom(data.room)
    else ElMessage.error(data.error ?? '入座失败')
  } catch {
    ElMessage.error('入座失败')
  }
}

async function standUp(): Promise<void> {
  if (!myName.value) return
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
  <div class="root-room" :class="`phase-${dayPhase.toLowerCase()}`">
    <header class="room-bar">
      <div class="bar-left">
        <span class="room-id">房间号：<strong>{{ room?.roomId ?? roomId ?? '...' }}</strong></span>
        <el-button size="small" @click="copyRoomId">📋 复制</el-button>
      </div>
      <div class="bar-center">
        <span class="conn">
          <i class="dot" :class="{ on: connected }"></i>{{ connected ? '已连接' : '重连中' }}
        </span>
        <span v-if="inGame" class="round-info">第 {{ snapshot?.round }} 轮 · 目标 {{ snapshot?.victoryTarget ?? 30 }} 声望</span>
        <span v-else class="round-info">目标 {{ snapshot?.victoryTarget ?? 30 }} 声望</span>
        <el-button size="small" plain @click="router.push('/rules/root')">📖 规则</el-button>
        <el-button size="small" plain @click="refresh">🔄 刷新</el-button>
      </div>
      <div class="bar-right">
        <el-button size="small" plain @click="goBackOrLobby(router)">⬅ 返回</el-button>
        <el-button size="small" plain @click="backToLobby">⬅ 回到大厅</el-button>
        <el-button v-if="isHost" size="small" type="danger" plain @click="dissolveRoom">🗑 解散</el-button>
      </div>
    </header>

    <div v-if="replacedNotice" class="banner">
      已在其他标签页打开同一房间，本页停止重连。
      <button type="button" class="link" @click="router.go(0)">重新进入</button>
    </div>

    <!-- 等待区：4 个派系即座位 -->
    <div v-if="room && !inGame" class="room-body">
      <section class="panel">
        <div class="waiting-head">
          <h2>茂林源记 · 等待开局</h2>
          <p class="hint">2-4 人 · 点击派系卡入座 · 先到 30 声望者获胜</p>
        </div>
        <div class="faction-grid">
          <div
            v-for="seat in room.seats"
            :key="seat.seatNo"
            class="faction-card"
            :class="{ occupied: !!seat.name, mine: seat.name === myName, free: !seat.name }"
            :style="{ '--faction': FACTION_META[seat.factionCode]?.color ?? '#888' }"
            @click="takeSeat(seat.factionCode)"
          >
            <div class="fc-icon">{{ FACTION_META[seat.factionCode]?.icon }}</div>
            <div class="fc-name">{{ FACTION_META[seat.factionCode]?.name }}</div>
            <div class="fc-en">{{ FACTION_META[seat.factionCode]?.en }}</div>
            <div class="fc-piece">制作件 · {{ FACTION_META[seat.factionCode]?.piece }}</div>
            <div class="fc-desc">{{ FACTION_META[seat.factionCode]?.desc }}</div>
            <div class="fc-occupant">
              <template v-if="seat.name">
                <span class="player-chip">{{ seat.name }}</span>
                <span v-if="seat.name === room.hostName" class="host-badge">房主</span>
                <button v-if="seat.name === myName" type="button" class="seat-act" @click.stop="standUp">起身</button>
              </template>
              <span v-else class="seat-empty-hint">点击入座</span>
            </div>
          </div>
        </div>
        <div class="waiting-ops">
          <button v-if="isHost" type="button" class="primary" :disabled="seatCount < 2" @click="startGame">
            开始对局（至少 2 人）
          </button>
          <p v-else class="hint">等待房主 {{ room.hostName }} 开局</p>
        </div>
      </section>
      <section class="panel">
        <h2>玩法说明</h2>
        <p class="rule-text">
          黎明执行派系自动效果，白天每回合 3 个行动点（搜刮 / 制作 / 行军 / 建造 / 布置 / 战斗 / 支配），
          夜晚按派系结算声望。战斗采用官方双 d12（面值 0~3）：攻击方取高、防守方取低，
          森林联盟防守时改取高骰；命中数受双方在该清空地的士兵数上限约束，防守方无士兵时攻击方 +1。
          先到 {{ snapshot?.victoryTarget ?? 30 }} 声望，或激活支配卡后达成控制条件即获胜。
          清空地由「士兵+建筑」计分最高者统治，标记（城堡、同情）与游侠棋子不计，平局则无人统治；
          制作费用按花色统计工坊/巢穴/同情（游侠按物品数），鸟卡为万能、可用任意花色制作件。
        </p>
      </section>
    </div>

    <!-- 对局区：左侧时段 / 个人流程，右侧主操作区 -->
    <div v-else-if="snapshot" class="room-body in-game">
      <aside class="side-rail">
        <!-- 天色阶段：当前角色 + 阶段合并为一块 -->
        <section class="rail-card phase-card">
          <span class="rail-eyebrow">{{ myFaction?.factionName ?? '当前派系' }} · 第 {{ snapshot.round }} 轮</span>
          <div class="phase-head">
            <span class="phase-icon">{{ phaseMeta.icon }}</span>
            <strong>{{ phaseMeta.label }}</strong>
          </div>
          <p>{{ phaseMeta.desc }}</p>
          <div class="phase-track">
            <span
              v-for="p in DAY_PHASES"
              :key="p.key"
              :class="{ on: p.key === dayPhase }"
            >{{ p.label }}</span>
          </div>
        </section>

        <!-- 三段时段行动：黎明 / 白天（从此选择行动）/ 夜晚 -->
        <section class="rail-card action-flow">
          <div class="flow-seg" :class="{ current: dayPhase === 'DAWN' }">
            <h3>🌅 黎明行动</h3>
            <ul class="seg-lines">
              <li v-for="(line, j) in myPhaseLines('DAWN')" :key="j">{{ line }}</li>
              <li v-if="!myPhaseLines('DAWN').length" class="hint">自动结算，无需操作</li>
            </ul>
          </div>

          <div class="flow-seg day-seg" :class="{ current: dayPhase === 'DAY' }">
            <h3>☀️ 白天行动 <small>（从此选择行动）</small></h3>
            <template v-if="snapshot.phase === 'TURN' && isMyTurn">
        <div v-if="isMyTurn" class="day-actions">
          <div v-for="choice in myDayActions" :key="choice.step" class="day-action-group">
            <div class="dag-head"><span class="dag-step">{{ choice.step }}</span>{{ choice.title }}</div>
            <div class="dag-items">
              <button
                v-for="item in choice.items"
                :key="item.label"
                type="button"
                class="act-btn day-item"
                :class="{ on: !!item.mode && actionMode === item.mode, pending: !item.implemented }"
                :title="item.hint"
                @click="runDayAction(item)"
              >{{ item.label }}<small v-if="!item.implemented">未接入</small></button>
            </div>
          </div>
          <div class="battle-group">
            <span>快速攻击：</span>
            <button
              v-for="p in snapshot.players.filter((x) => x.name !== myName)"
              :key="p.seatNo"
              type="button" class="act-btn small" @click="battleBySeat(p.seatNo)"
            >{{ p.name }}</button>
          </div>
          <button type="button" class="act-btn" @click="dominance">🏁 支配 <small>需 ≥10 声望</small></button>
          <button type="button" class="act-btn end" @click="endTurn">⏭ 结束回合</button>
        </div>
        <div v-if="actionMode === 'MOVE'" class="move-panel">
          <p class="hint">
            {{ moveFrom ? `起点：${boardCells.find((c) => c.id === moveFrom)?.name ?? moveFrom}，点选相邻清空地作为终点`
              : '先点选有己方棋子的清空地作为起点，再点选终点' }}
            <template v-if="myFaction?.factionCode === 'ALLIANCE'">
              · 进入有 3 名以上敌方士兵的清空地需额外支付 1 张民意牌
            </template>
          </p>
          <div v-if="moveFrom" class="move-choices">
            <div class="move-row">
              <span>♟️ 士兵（可移 {{ moveWarriors }}）</span>
              <button type="button" @click="bumpMovePiece('WARRIOR', -1, moveWarriors)">−</button>
              <b>{{ moveDraft.WARRIOR ?? 0 }}</b>
              <button type="button" @click="bumpMovePiece('WARRIOR', 1, moveWarriors)">+</button>
            </div>
            <div class="move-row">
              <span>🔸 标记（可移 {{ moveTokens }}）</span>
              <button type="button" @click="bumpMovePiece('TOKEN', -1, moveTokens)">−</button>
              <b>{{ moveDraft.TOKEN ?? 0 }}</b>
              <button type="button" @click="bumpMovePiece('TOKEN', 1, moveTokens)">+</button>
            </div>
            <div v-if="moveBuildings > 0" class="move-row">
              <span>🏠 建筑（可移 {{ moveBuildings }}）</span>
              <select v-model="moveBuildingType">
                <option v-for="type in moveBuildingTypes" :key="type" :value="type">
                  {{ BUILDING_LABEL[type] ?? type }}
                </option>
              </select>
              <button type="button"
                @click="bumpMovePiece(moveBuildingKey, -1, moveSourcePieces.find((p) => p.subtype === moveBuildingType)?.count ?? 0)">−</button>
              <b>{{ moveDraft[moveBuildingKey] ?? 0 }}</b>
              <button type="button"
                @click="bumpMovePiece(moveBuildingKey, 1, moveSourcePieces.find((p) => p.subtype === moveBuildingType)?.count ?? 0)">+</button>
            </div>
          </div>
          <p class="hint">未选择棋子时默认移动起点的全部士兵；一次行军可搬任意棋子组合。</p>
        </div>
            </template>
            <p v-else class="hint">
              {{ isConfirmPhase ? '黎明/夜晚自动结算中…' : `等待 ${currentPlayer?.name ?? '其他玩家'} 行动…` }}
            </p>
          </div>

          <div class="flow-seg" :class="{ current: dayPhase === 'NIGHT' }">
            <h3>🌙 夜晚行动</h3>
            <ul class="seg-lines">
              <li v-for="(line, j) in myPhaseLines('NIGHT')" :key="j">{{ line }}</li>
              <li v-if="!myPhaseLines('NIGHT').length" class="hint">自动结算，无需操作</li>
            </ul>
          </div>
        </section>
      </aside>

      <main class="game-main">
      <!-- 分数统计条：替代原状态栏，只显示各派系声望与剩余行动点 -->
      <div class="score-strip">
        <span
          v-for="p in snapshot.players"
          :key="p.seatNo"
          class="ss-item"
          :class="{ active: p.seatNo === snapshot.currentSeatNo, mine: p.name === myName }"
          :style="{ '--faction': p.color }"
        >
          {{ FACTION_META[p.factionCode]?.icon }} {{ p.name }}
          <strong>{{ p.vp }}</strong>
        </span>
        <span v-if="snapshot.phase === 'TURN'" class="ss-actions">剩 {{ snapshot.actionsLeft }} 点行动</span>
        <span v-if="snapshot.dominance" class="ss-dom">
          🏁 {{ playerBySeat.get(snapshot.dominance.seatNo)?.name }} 已激活支配卡
        </span>
      </div>

<!-- 开局布置面板 -->
      <section v-if="inSetup" class="panel setup-panel">
        <h2>开局布置 <small>（{{ setupStageLabel }}）</small></h2>
        <p class="hint">{{ setup?.hint ?? '正在初始化布置…' }}</p>
        <div v-if="isMySetupTurn" class="setup-controls">
          <div v-if="setup?.stage === 'CAT_BUILDINGS'" class="setup-options">
            <button
              v-for="type in setup.buildings"
              :key="type"
              type="button"
              class="setup-option"
              :class="{ on: setupBuilding === type }"
              @click="chooseBuilding(type)"
            >{{ BUILDING_LABEL[type] ?? type }}</button>
          </div>
          <div v-if="setup?.stage === 'EYRIE_LEADER'" class="setup-options">
            <button
              v-for="option in setup.leaders"
              :key="option.key"
              type="button"
              class="setup-option"
              :title="option.detail"
              @click="chooseLeader(option.key)"
            >{{ option.label }}</button>
          </div>
          <div v-if="setup?.stage === 'VAGABOND_IDENTITY'" class="setup-options">
            <button
              v-for="option in setup.vagabonds"
              :key="option.key"
              type="button"
              class="setup-option"
              :title="option.detail"
              @click="chooseVagabond(option.key)"
            >{{ option.label }}</button>
          </div>
          <p v-if="setupNeedsClearing" class="hint">在地图上点选高亮的清空地完成布置。</p>
        </div>
        <p v-else class="hint">等待 {{ setupActorName }} 完成布置…</p>
      </section>

      <!-- 地图棋盘 -->
      <section class="panel map-board">
        <h2>森林版图 <small>（{{ actionMode === 'NONE' ? '点选清空地查看'
          : actionMode === 'MOVE' ? (moveFrom ? '再点终点清空地' : '先点起点清空地')
          : '点选清空地作为目标' }}）</small></h2>
        <div class="map-wrap">
          <svg
            class="map-svg"
            :viewBox="`0 0 ${MAP_VIEW_W} ${MAP_VIEW_H}`"
            preserveAspectRatio="xMidYMid meet"
          >
            <line
              v-for="l in clearingLines"
              :key="l.id" class="road"
              :x1="l.x1" :y1="l.y1" :x2="l.x2" :y2="l.y2"
            />
            <g
              v-for="cell in boardCells"
              :key="cell.id"
              class="node"
              :class="{
                selected: selectedClearing === cell.id,
                mine: cell.live && cell.live.rulerSeatNo === mySeat && !!mySeat,
                ruled: !!cell.live && cell.live.rulerSeatNo !== 0,
                targetable: (isMyTurn && actionMode !== 'NONE')
                  || (isMySetupTurn && setupNeedsClearing && setupLegalClearings.has(cell.id)),
                'setup-target': isMySetupTurn && setupNeedsClearing && setupLegalClearings.has(cell.id),
                'move-source': actionMode === 'MOVE' && moveFrom === cell.id,
                martial: actionMode === 'MOVE' && myFaction?.factionCode === 'ALLIANCE'
                  && enemyWarriorCount(cell.live) >= 3,
              }"
              :style="{
                '--rule': cell.live && cell.live.rulerSeatNo
                  ? (playerBySeat.get(cell.live.rulerSeatNo)?.color ?? '#888') : 'transparent',
              }"
              @click="selectClearing(cell)"
            >
              <circle :cx="mapX(cell.x)" :cy="cell.y" :r="cell.r" class="node-circle" />
              <rect
                v-for="(p, i) in cell.slotPos"
                :key="i"
                :x="nodeSlotRect(cell, p).x" :y="nodeSlotRect(cell, p).y"
                width="3" height="2.4" rx="0.6"
                class="node-slot"
              />
              <path v-if="cell.ruin" :d="nodeRuinPath(cell)" class="node-ruin" />
              <text :x="mapX(cell.x)" :y="cell.y - cell.r * 0.55" class="node-name" text-anchor="middle">
                {{ SUIT_META[cell.suit]?.emoji }} {{ cell.name }}
              </text>
              <text
                v-for="(pc, i) in (cell.live?.pieces ?? [])"
                :key="i"
                :x="nodePiecePos(cell, i).x"
                :y="nodePiecePos(cell, i).y"
                :style="pieceStyle(pc)"
                class="node-piece"
                text-anchor="middle"
              >{{ PIECE_ICON[pc.kind] }}{{ pc.count > 1 ? `×${pc.count}` : '' }}</text>
            </g>
          </svg>
        </div>
        <div v-if="selectedCell" class="clearing-detail">
          已选：<strong>{{ selectedCell.name }}</strong>
          <span>{{ SUIT_META[selectedCell.suit]?.zh }}花色 · {{ selectedCell.slots }} 建筑槽 ·
            统治者 {{ selectedCell.live?.rulerSeatNo
              ? (playerBySeat.get(selectedCell.live.rulerSeatNo)?.name ?? '—') : '无' }}</span>
          <span v-if="selectedCell.live?.ruleScores?.length">
            统治分 {{ selectedCell.live.ruleScores
              .map((r) => `${playerBySeat.get(r.seatNo)?.name ?? r.seatNo}:${r.score}`).join(' / ') }}
          </span>
          <span v-if="buildingEntries(selectedCell.live).length">
            建筑 {{ buildingEntries(selectedCell.live)
              .map(([type, n]) => `${BUILDING_LABEL[type as RootBuildingType] ?? type}×${n}`).join('、') }}
          </span>
          <span v-if="myFaction?.factionCode === 'ALLIANCE' && enemyWarriorCount(selectedCell.live) >= 3" class="warn">
            戒严区：{{ enemyWarriorCount(selectedCell.live) }} 名敌方士兵，进入需额外支付 1 张民意牌
          </span>
        </div>
      </section>

      <section v-if="rankings.length" class="panel">
        <h2>最终排名</h2>
        <ol class="rank-list">
          <li v-for="r in rankings" :key="r.seatNo" :class="{ winner: r.rankNo === 1 }">
            <span class="rank-no">{{ r.rankNo }}</span>
            <span class="rank-name">{{ r.name }}</span>
            <span class="rank-faction">{{ r.factionName }}</span>
            <strong class="rank-vp">{{ r.vp }} 声望</strong>
          </li>
        </ol>
      </section>

      </main>

      <aside class="right-rail">
      <section class="panel trait-panel">
        <h2>派系被动技能 <small>（{{ myFaction?.factionName ?? '当前派系' }}）</small></h2>
        <ul class="trait-list">
          <li v-for="(tr, i) in myTraits" :key="i">{{ tr.zh }}</li>
          <li v-if="!myTraits.length" class="hint">入座后显示该派系的被动技能。</li>
        </ul>
      </section>

      <!-- 手牌：接入卡面素材，双击查看技能效果 -->
      <section v-if="inGame && snapshot.myHand.length" class="panel hand-panel">
        <h2>我的手牌 <small>（{{ snapshot.myHand.length }} 张 · 牌库 {{ snapshot.deckCount }}）</small></h2>
        <div class="hand-row">
          <button
            v-for="card in snapshot.myHand"
            :key="card.key"
            type="button"
            class="hand-card"
            :class="{ selected: selectedCard === card.key, locked: !card.craftable && card.kind === 'CRAFT' }"
            :style="{ '--suit': SUIT_META[card.suit.toLowerCase()]?.color ?? '#888' }"
            @click="selectedCard = selectedCard === card.key ? null : card.key"
            @dblclick="showCardEffect(card)"
            @mouseenter="showHoverTip($event, card)"
            @mouseleave="hideHoverTip"
          >
            <img :src="`/art/root/library/card/${card.imageKey}.webp`" :alt="card.name" loading="lazy" />
            <span class="hc-badge">{{ card.kind === 'DOMINANCE' ? '🏁' : SUIT_META[card.suit.toLowerCase()]?.emoji }}</span>
          </button>
        </div>
        <div
          v-if="hoverTip"
          class="card-hover-tip"
          :style="{ left: `${hoverPos.x + 14}px`, top: `${hoverPos.y + 14}px` }"
        >
          <strong class="cht-name">{{ hoverTip.name }}</strong>
          <div class="cht-row"><span>卡牌类型</span><b>{{ hoverTip.type }}</b></div>
          <div class="cht-row"><span>制作费用</span><b>{{ hoverTip.workshopCost }}</b></div>
          <p class="cht-effect">{{ hoverTip.effect }}</p>
        </div>
        <div
          v-if="activeCard"
          class="card-effect"
          :style="{ '--suit': SUIT_META[activeCard.suit.toLowerCase()]?.color ?? '#888' }"
        >
          <div class="ce-head">
            <strong>{{ cardNameOf(activeCard) }}</strong>
            <span>{{ activeCard.kind === 'DOMINANCE' ? '支配卡' : '制作卡' }} ·
              {{ SUIT_META[activeCard.suit.toLowerCase()]?.zh }} · {{ activeCard.vp }} VP</span>
            <button type="button" class="ce-close" @click="activeCard = null">✕</button>
          </div>
          <p>{{ cardEffectOf(activeCard) }}</p>
        </div>
        <p class="hint">鼠标悬浮查看卡牌类型、效果与制作费用；单击选牌后再点「制作」可指定卡牌；双击卡面固定显示技能；置灰卡表示缺少对应花色的制作件。</p>
      </section>

      </aside>

      <section class="panel faction-board">
        <h2>派系建筑区 <small>（{{ myFaction?.factionName ?? '当前派系' }}）</small></h2>
        <div class="faction-board-grid">
          <div v-for="item in factionBoard" :key="item.label" class="fb-item">
            <span class="fb-label">{{ item.label }}</span>
            <strong class="fb-value">{{ item.value }}</strong>
            <small class="fb-hint">{{ item.hint }}</small>
          </div>
          <p v-if="!factionBoard.length" class="hint">入座后显示你的派系建筑与资源。</p>
        </div>
      </section>
    </div>

    <div v-else class="loading">正在进入房间…</div>
  </div>
</template>

<style scoped lang="scss">
@use '../../styles/room' as room;

@include room.room-bar;
@include room.round-info;
@include room.conn-dot;
@include room.room-banner;

.root-room {
  max-width: 1180px; margin: 0 auto; padding: 16px; min-height: 100vh;
  transition: background 0.8s ease;
  &.phase-dawn { background: linear-gradient(180deg, rgba(255, 183, 94, 0.22), transparent 48%); }
  &.phase-day { background: linear-gradient(180deg, rgba(255, 236, 160, 0.16), transparent 48%); }
  &.phase-night { background: linear-gradient(180deg, rgba(58, 82, 138, 0.28), transparent 58%); }
}
.room-body { display: flex; flex-direction: column; gap: 14px; }
/* 对局区：页眉之下的「左阶段 / 中地图 / 右技能手牌」三栏 + 底部派系通栏 */
.room-body.in-game {
  display: grid;
  grid-template-columns: 230px minmax(0, 1fr) 260px;
  grid-template-areas:
    'side main right'
    'board board board';
  gap: 12px;
  align-items: start;
  margin-left: -16px;
  > .side-rail { grid-area: side; }
  > .game-main { grid-area: main; }
  > .right-rail { grid-area: right; }
  > .faction-board { grid-area: board; }
  @media (max-width: 1200px) {
    grid-template-columns: 220px minmax(0, 1fr);
    grid-template-areas: 'side main' 'right right' 'board board';
    .right-rail { position: static; }
  }
  @media (max-width: 760px) {
    grid-template-columns: 1fr;
    grid-template-areas: 'side' 'main' 'right' 'board';
    margin-left: 0;
  }
}
.side-rail {
  position: sticky; top: 12px;
  display: flex; flex-direction: column; gap: 12px;
  .rail-card { border-radius: 0 12px 12px 0; border-left-width: 3px; }
  @media (max-width: 760px) { position: static; }
}
.game-main,
.right-rail {
  display: flex; flex-direction: column; gap: 14px; min-width: 0;
}
.right-rail { position: sticky; top: 12px; }
.rail-card {
  background: var(--surface-1, #fff);
  border: 1px solid var(--line, #e5e7eb);
  border-radius: 12px;
  padding: 14px;
  h3 { margin: 0 0 8px; font-size: 14px; }
}
.rail-eyebrow { display: block; font-size: 11px; color: var(--muted, #6b7280); }
.phase-card {
  border-left: 4px solid #e8a33d;
  transition: border-color 0.6s ease;
  .phase-night & { border-left-color: #3f5d9e; }
  .phase-day & { border-left-color: #e6bc46; }
  p { font-size: 12px; line-height: 1.6; color: var(--muted, #6b7280); margin: 6px 0 10px; }
}
.phase-head { display: flex; align-items: center; gap: 8px; margin-top: 4px; strong { font-size: 20px; } }
.phase-icon { font-size: 24px; }
.phase-track { display: flex; gap: 4px; span {
  flex: 1; text-align: center; font-size: 11px; padding: 3px 0;
  border-radius: 999px; background: var(--bg-soft, #f3f4f6); color: var(--muted, #6b7280);
  &.on { background: #2f7d4f; color: #fff; font-weight: 700; }
} }
/* 左栏三段式时段行动区 */
.action-flow { padding: 0; overflow: hidden; }
.flow-seg {
  padding: 12px 14px;
  border-bottom: 1px solid var(--line, #e5e7eb);
  &:last-child { border-bottom: none; }
  h3 { margin: 0 0 8px; font-size: 13px; small { font-size: 11px; font-weight: 400; color: var(--muted, #6b7280); } }
  &.current { background: rgba(47, 125, 79, 0.08); }
}
.day-actions { display: flex; flex-direction: column; gap: 10px; }
.day-action-group {
  border: 1px solid var(--line, #e5e7eb); border-radius: 8px; padding: 8px 10px;
  background: var(--surface-2, #f8fafc);
  .dag-head {
    display: flex; align-items: center; gap: 6px; font-size: 12px; font-weight: 700;
    color: var(--text, #1f2937); margin-bottom: 7px;
  }
  .dag-step {
    display: inline-grid; place-items: center; width: 18px; height: 18px; flex: none;
    border-radius: 50%; background: #2f7d4f; color: #fff; font-size: 11px;
  }
  .dag-items { display: flex; flex-wrap: wrap; gap: 6px; }
  .day-item { padding: 6px 10px; font-size: 12px; small { display: inline; margin-left: 4px; font-size: 9px; } }
  .day-item.pending { opacity: .62; border-style: dashed; cursor: help; }
}
.seg-lines {
  list-style: none; margin: 0; padding: 0;
  li { font-size: 11px; line-height: 1.6; color: var(--muted, #6b7280); padding: 2px 0 2px 10px; position: relative; }
  li::before { content: '·'; position: absolute; left: 0; }
  li.hint::before { display: none; }
}
.panel {
  background: var(--surface-1, #fff);
  border: 1px solid var(--line, #e5e7eb);
  border-radius: 12px;
  padding: 18px;
  h2 { margin: 0 0 12px; font-size: 16px; small { font-size: 12px; font-weight: 400; color: var(--muted, #6b7280); } }
}
.hint { color: var(--muted, #6b7280); font-size: 13px; margin: 6px 0 0; }
.rule-text { color: var(--text, #1f2937); font-size: 13px; line-height: 1.8; margin: 0; }

.faction-grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 12px; @media (max-width: 640px) { grid-template-columns: 1fr; } }
.faction-card {
  border: 2px solid var(--line, #e5e7eb); border-left: 6px solid var(--faction, #888);
  border-radius: 10px; padding: 14px; cursor: pointer; transition: box-shadow 0.2s, transform 0.2s;
  &:hover { box-shadow: 0 4px 16px rgba(0,0,0,.08); transform: translateY(-2px); }
  &.mine { background: color-mix(in srgb, var(--faction, #888) 8%, transparent); }
  &.free { opacity: .85; }
}
.fc-icon { font-size: 28px; }
.fc-name { font-weight: 700; font-size: 16px; margin-top: 4px; }
.fc-en { font-size: 11px; color: var(--muted, #6b7280); }
.fc-piece { font-size: 12px; margin-top: 6px; color: var(--faction, #888); }
.fc-desc { font-size: 12px; color: var(--muted, #6b7280); margin-top: 2px; }
.fc-occupant { margin-top: 10px; display: flex; align-items: center; gap: 8px; min-height: 26px; }
.player-chip { background: var(--faction, #888); color: #fff; border-radius: 999px; padding: 2px 10px; font-size: 12px; }
.host-badge { display: inline-block; margin-left: 4px; padding: 1px 6px; border-radius: 8px; font-size: 10px; color: var(--color-primary, #2f7d4f); border: 1px solid var(--color-primary, #2f7d4f); vertical-align: middle; }
.seat-act { font-size: 11px; border: 1px solid var(--line, #e5e7eb); background: transparent; border-radius: 4px; padding: 1px 8px; cursor: pointer; }
.seat-empty-hint { font-size: 12px; color: var(--muted, #6b7280); }
.waiting-head { text-align: center; h2 { font-family: var(--font-display); font-weight: 400; margin: 0 0 6px; } }
.waiting-ops { margin-top: 16px; display: flex; align-items: center; justify-content: center; gap: 12px; .primary { background: var(--color-primary, #2f7d4f); color: #fff; border: 1px solid var(--color-primary, #2f7d4f); border-radius: 999px; padding: 10px 22px; font-size: 14px; cursor: pointer; &:disabled { opacity: .5; cursor: not-allowed; } } }

/* 中栏顶部：精简分数统计条（替代原状态栏） */
.score-strip {
  display: flex; flex-wrap: wrap; align-items: center; gap: 8px;
  padding: 8px 12px; border: 1px solid var(--line, #e5e7eb); border-radius: 10px;
  background: var(--surface-1, #fff); font-size: 13px;
  .ss-item {
    display: inline-flex; align-items: center; gap: 5px;
    padding: 3px 10px; border-radius: 999px; border: 1px solid transparent;
    background: color-mix(in srgb, var(--faction, #888) 8%, transparent);
    strong { color: var(--faction, #888); font-size: 15px; }
    &.active { border-color: var(--faction, #888); box-shadow: 0 0 0 1px var(--faction, #888); }
    &.mine { font-weight: 700; }
  }
  .ss-actions { margin-left: auto; font-size: 12px; color: var(--muted, #6b7280); }
  .ss-dom { font-size: 12px; color: #92400e; background: #fef3c7; border-radius: 999px; padding: 3px 10px; }
}

/* 右栏：派系被动技能 */
.trait-panel h2 { font-size: 14px; }
.trait-list {
  list-style: none; margin: 0; padding: 0;
  li {
    position: relative; padding: 6px 0 6px 14px; font-size: 12px; line-height: 1.6;
    border-bottom: 1px dashed var(--line, #e5e7eb);
    &::before { content: ''; position: absolute; left: 2px; top: 13px; width: 5px; height: 5px;
      border-radius: 50%; background: #2f7d4f; }
    &:last-child { border-bottom: none; }
    &.hint::before { display: none; }
  }
}

/* 底部通栏：派系建筑区（纯实时统计，无面板图） */
.faction-board {
  h2 { font-size: 14px; }
  .faction-board-grid { display: flex; flex-wrap: wrap; gap: 10px; }
  .fb-item {
    display: flex; align-items: baseline; gap: 8px; flex-wrap: wrap;
    min-width: 190px; flex: 1 1 190px; padding: 10px 12px;
    border: 1px solid var(--line, #e5e7eb); border-left: 3px solid #2f7d4f;
    border-radius: 8px; background: var(--surface-2, #f8fafc);
  }
  .fb-label { font-size: 13px; font-weight: 700; }
  .fb-value { font-size: 15px; color: #2f7d4f; }
  .fb-hint { flex: 1 1 100%; font-size: 11px; color: var(--muted, #6b7280); }
}

/* 地图棋盘 */
/* 地图棋盘：1:1 线稿风格，SVG 节点可直接点选 */
.map-wrap { position: relative; width: 100%; max-width: 640px; margin-inline: auto; aspect-ratio: 1 / 1; border-radius: 10px; overflow: hidden; border: 2px solid #222; background: #fffdf8; }
.map-svg { position: absolute; inset: 0; width: 100%; height: 100%; }
.road { stroke: #222; stroke-width: 1.6; stroke-linecap: round; opacity: .9; vector-effect: non-scaling-stroke; }
.node { cursor: default; }
.node.targetable { cursor: pointer; }
.node-circle,
.node-slot,
.node-ruin {
  fill: #fff;
  stroke: #222;
  stroke-width: 1.6;
  vector-effect: non-scaling-stroke;
}
.node-slot,
.node-ruin { stroke-width: 1.4; }
.node.ruled .node-circle { stroke: var(--rule); stroke-width: 2.6; }
.node.mine .node-circle { fill: #fff3d6; }
.node.selected .node-circle { stroke: #f59e0b; stroke-width: 3.2; }
.node.move-source .node-circle { stroke: #2f7d4f; stroke-width: 3.6; stroke-dasharray: 3 1.2; }
.node.martial .node-circle { stroke: #dc2626; stroke-width: 3; stroke-dasharray: 2 1; }
.node.targetable:hover .node-circle { fill: #eaf6ee; }
.node.setup-target .node-circle { fill: #fff7e6; stroke: #e8a33d; stroke-width: 3; stroke-dasharray: 2 1.4; }
.node.setup-target:hover .node-circle { fill: #ffe9b8; }
.node-name { font-size: 2.5px; fill: #4a3520; font-weight: 500; pointer-events: none; }
.node-piece { font-size: 2.6px; fill: var(--pc, #222); pointer-events: none; }
.clearing-detail { margin-top: 10px; font-size: 12px; display: flex; gap: 10px; flex-wrap: wrap; color: var(--muted, #6b7280); }
.clearing-detail .warn { color: #dc2626; font-weight: 600; }

.setup-panel { border-left: 4px solid #e8a33d; }
.setup-controls { margin-top: 10px; }
.setup-options { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 10px; }
.setup-option {
  border: 1px solid var(--line, #e5e7eb); background: var(--surface-1, #fff);
  border-radius: 8px; padding: 7px 14px; font-size: 13px; cursor: pointer;
  &:hover { border-color: #e8a33d; }
  &.on { border-color: #e8a33d; background: #fff7e6; box-shadow: 0 0 0 2px #e8a33d; }
}
.action-row { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; }
.act-btn {
  border: 1px solid var(--line, #e5e7eb); background: var(--surface-1, #fff);
  border-radius: 8px; padding: 8px 14px; font-size: 14px; cursor: pointer;
  small { display: block; font-size: 10px; color: var(--muted, #6b7280); }
  &.small { font-size: 12px; padding: 5px 10px; }
  &.on { border-color: #2f7d4f; background: #eaf6ee; box-shadow: 0 0 0 2px #2f7d4f; }
  &.end { background: #1f2937; color: #fff; border-color: #1f2937; }
  &:hover { border-color: #2f7d4f; }
}
.battle-group { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; font-size: 12px; }
.move-panel {
  margin-top: 10px; padding: 10px 12px; border: 1px dashed #2f7d4f; border-radius: 8px;
  background: var(--surface-2, #f8fafc);
}
.move-choices { display: flex; flex-wrap: wrap; gap: 8px 18px; margin-top: 8px; }
.move-row { display: flex; align-items: center; gap: 6px; font-size: 12px;
  button { width: 24px; height: 24px; border: 1px solid var(--line, #e5e7eb); border-radius: 6px;
    background: var(--surface-1, #fff); cursor: pointer; }
  select { border: 1px solid var(--line, #e5e7eb); border-radius: 6px; padding: 2px 4px; font-size: 12px; }
  b { min-width: 16px; text-align: center; }
}

.hand-row { display: flex; gap: 8px; flex-wrap: wrap; }
.hand-card {
  position: relative; width: 66px; height: 92px; padding: 0; overflow: hidden;
  border: 2px solid var(--suit, #888); border-radius: 6px; background: #f3f4f6; cursor: pointer;
  img { width: 100%; height: 100%; object-fit: cover; }
  &.selected { box-shadow: 0 0 0 3px #f59e0b; }
  &.locked { filter: grayscale(.7); opacity: .6; }
  .hc-badge { position: absolute; left: 2px; top: 2px; font-size: 12px; background: rgba(255,255,255,.85); border-radius: 4px; padding: 0 3px; }
}
.card-hover-tip {
  position: fixed; z-index: 3000; width: 224px; padding: 10px 12px; pointer-events: none;
  border: 1px solid var(--line, #e5e7eb); border-radius: 8px;
  background: var(--surface-1, #fff); color: var(--text, #1f2937);
  box-shadow: 0 8px 24px rgba(0, 0, 0, .18);
  .cht-name { display: block; margin-bottom: 6px; font-size: 14px; }
  .cht-row { display: flex; justify-content: space-between; gap: 8px; font-size: 12px; line-height: 1.8;
    span { color: var(--muted, #6b7280); }
    b { font-weight: 600; }
  }
  .cht-effect { margin: 6px 0 0; padding-top: 6px; border-top: 1px dashed var(--line, #e5e7eb); font-size: 12px; line-height: 1.6; }
}
.card-effect {
  margin-top: 10px; padding: 10px 12px;
  border: 1px solid var(--line, #e5e7eb); border-left: 3px solid var(--suit, #888);
  border-radius: 8px; background: var(--surface-2, #f8fafc);
  .ce-head { display: flex; align-items: center; gap: 10px; font-size: 13px; }
  .ce-head strong { color: var(--suit, #333); }
  .ce-head span { font-size: 11px; color: var(--muted, #6b7280); }
  .ce-close { margin-left: auto; border: none; background: transparent; cursor: pointer; color: var(--muted, #6b7280); }
  p { margin: 6px 0 0; font-size: 12px; line-height: 1.7; }
}
.rank-list { list-style: none; margin: 0; padding: 0; li { display: flex; align-items: center; gap: 10px; padding: 8px 10px; border-bottom: 1px solid var(--line, #e5e7eb); &.winner { background: #fef3c7; font-weight: 700; } } }
.rank-no { width: 24px; text-align: center; color: var(--muted, #6b7280); }
.rank-name { flex: 1; }
.rank-faction { font-size: 12px; color: var(--muted, #6b7280); }
.rank-vp { font-size: 13px; }
.loading { text-align: center; padding: 60px 0; color: var(--muted, #6b7280); }
</style>
