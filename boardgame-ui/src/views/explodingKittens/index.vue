<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import * as api from '@/api/ek'
import type { EkCard, EkCardType, EkRank, EkRoomInfo, EkSnapshot } from '@/api/ek'
import { useChat, type ChatMessage } from '@/composables/useChat'
import { useGameWebSocket } from '@/composables/useGameWebSocket'
import { forgetLastRoom } from '@/composables/useLastRoom'
import { useRoomEntry } from '@/composables/useRoomEntry'
import { copyText } from '@/utils/clipboard'
import { goBackOrLobby } from '@/utils/navigation'

const router = useRouter()

const room = ref<EkRoomInfo | null>(null)
const snapshot = ref<EkSnapshot | null>(null)
const rankings = ref<EkRank[]>([])
const resultDialog = ref(false)
const resultShown = ref(false)
const myName = ref('')
const actionLogs = ref<ChatMessage[]>([])
const chatBox = ref<HTMLElement | null>(null)

/** 手牌多选（用于猫卡组合）与拆弹插回弹窗 */
const selectedIds = ref<string[]>([])
const insertDialog = ref(false)
const insertPosition = ref(1)
const pendingFuture = ref<EkCard[]>([])
/** 组合拿牌：目标玩家按钮列表是否展开（替代原来的数字输入框） */
const pickingComboTarget = ref(false)

const CARD_META: Record<EkCardType, { name: string; glyph: string; color: string }> = {
  EXPLODING_KITTEN: { name: '爆炸猫', glyph: '💥', color: '#c0392b' },
  DEFUSE: { name: '拆弹猫', glyph: '🔧', color: '#27ae60' },
  SKIP: { name: '跳过', glyph: '⛔', color: '#8e5cc7' },
  ATTACK: { name: '攻击', glyph: '⚔️', color: '#d35400' },
  SEE_FUTURE: { name: '预见未来', glyph: '👁️', color: '#2980b9' },
  SHUFFLE: { name: '洗牌', glyph: '🔀', color: '#16a085' },
  FERAL_CAT: { name: '野猫', glyph: '🐾', color: '#d68910' },
  CAT: { name: '猫', glyph: '🐱', color: '#7f8c8d' },
}
/** 9 种普通猫各有独立名字与图案；配色按卡类统一（猫=黄、功能=蓝）。 */
const CAT_KIND_META: Record<string, { name: string; glyph: string; color: string }> = {
  BEARD: { name: '大胡子猫', glyph: '🧔', color: '#8e5cc7' },
  BUNNY: { name: '兔耳猫', glyph: '🐰', color: '#e84393' },
  TACO: { name: '玉米卷猫', glyph: '🌮', color: '#d68910' },
  MELON: { name: '西瓜猫', glyph: '🍉', color: '#27ae60' },
  SPHYNX: { name: '斯芬克斯猫', glyph: '🐈‍⬛', color: '#b7950b' },
  CLOWNFISH: { name: '小丑鱼猫', glyph: '🐠', color: '#e67e22' },
  HAPPY: { name: '开心猫', glyph: '😸', color: '#f0b429' },
  PARTY: { name: '派对猫', glyph: '🎉', color: '#9b59b6' },
  WATERSLIDE: { name: '滑水猫', glyph: '🛝', color: '#2980b9' },
}
const COMBO_NAME: Record<string, string> = {
  PAIR: '对子（2 张同种猫）', TRIPLE: '三条（3 张同种猫）', RUN: '三不同（3 种猫）',
  FULL_HOUSE: '葫芦（3+2 张）', RAINBOW: '彩虹（5 种不同猫）',
}
const SEAT_COLORS = ['#c0392b', '#2980b9', '#d68910', '#27ae60', '#8e5cc7']

function whoColor(who: string): string {
  if (who === 'system') return 'var(--muted)'
  const seatNo = room.value?.seats.find((s) => s.name === who)?.seatNo
    ?? snapshot.value?.players.find((p) => p.name === who)?.seatNo
  return seatNo ? SEAT_COLORS[(seatNo - 1) % SEAT_COLORS.length] : 'var(--ink)'
}

function appendAction(who: string, text: string): void {
  if (!text) return
  actionLogs.value.push({ who, text, whoClass: '' })
  if (actionLogs.value.length > 40) actionLogs.value.shift()
}

const CAT_COLOR = '#f0b429'
const FUNCTION_COLOR = '#2980b9'
const DEFUSE_COLOR = '#27ae60'

function cardVisual(card: EkCard): { name: string; glyph: string; color: string } {
  if (card.type === 'CAT') {
    const kind = CAT_KIND_META[card.catKind]
    return { name: kind?.name ?? '猫', glyph: kind?.glyph ?? '🐱', color: CAT_COLOR }
  }
  const meta = CARD_META[card.type] ?? { name: card.type, glyph: '❓', color: '#7f8c8d' }
  // 炸弹牌红色警示、拆弹猫绿色、其余功能牌蓝色。
  const color = card.type === 'EXPLODING_KITTEN' ? '#c0392b'
    : card.type === 'DEFUSE' ? DEFUSE_COLOR
    : FUNCTION_COLOR
  return { ...meta, color }
}

function cardName(card: EkCard): string {
  const v = cardVisual(card)
  return `${v.glyph} ${v.name}`
}

function effectText(effect: string): string {
  const map: Record<string, string> = {
    SKIP: '跳过', ATTACK: '攻击（下家摸牌翻倍）', SEE_FUTURE: '预见未来',
    SHUFFLE: '洗牌', FERAL_CAT: '野猫偷牌', PAIR: '对子', TRIPLE: '三条',
    RUN: '顺子', FULL_HOUSE: '葫芦', RAINBOW: '彩虹', DEFUSE: '拆弹',
    EXPLODE_DEFUSE_PENDING: '摸到爆炸猫，等待拆弹', EXPLODED_OUT: '爆炸出局', DRAW: '摸牌',
  }
  return map[effect] ?? effect ?? ''
}

function adoptRoom(next: EkRoomInfo | null | undefined): void {
  if (!next) return
  room.value = {
    ...next,
    mySeatNo: next.mySeatNo
      ?? next.seats.find((s) => s.name === myName.value)?.seatNo
      ?? room.value?.mySeatNo
      ?? null,
  }
}

function syncMySeat(): void {
  if (!room.value || room.value.mySeatNo != null || !snapshot.value) return
  const mine = snapshot.value.players.find((p) => p.name === myName.value)?.seatNo
  if (mine) room.value = { ...room.value, mySeatNo: mine }
}

function handleMessage(msg: { type?: string; playerName?: string; payload?: Record<string, any> }): void {
  const payload = msg?.payload ?? {}
  switch (msg?.type) {
    case 'PLAYER_JOINED':
    case 'SEAT_CHANGED':
      adoptRoom(payload.room as EkRoomInfo | null)
      if (payload.snapshot) snapshot.value = payload.snapshot as EkSnapshot
      break
    case 'GAME_START':
      adoptRoom(payload.room as EkRoomInfo | null)
      rankings.value = []
      resultShown.value = false
      resultDialog.value = false
      selectedIds.value = []
      pickingComboTarget.value = false
      insertDialog.value = false
      pendingFuture.value = []
      actionLogs.value = []
      appendAction('system', '对局开始')
      break
    case 'STATE_SYNC': {
      const wasPending = snapshot.value?.myPendingExplode ?? false
      snapshot.value = payload as unknown as EkSnapshot
      syncMySeat()
      // 中途进入已结束房间：快照里带排名，补一次供结算弹窗使用
      if (snapshot.value.status === 'FINISHED' && snapshot.value.rankings?.length && !rankings.value.length) {
        rankings.value = snapshot.value.rankings
      }
      // 本人进入拆弹挂起 → 打开插回弹窗
      if (snapshot.value?.myPendingExplode && !wasPending) {
        insertDialog.value = true
        insertPosition.value = 1
      }
      if (!snapshot.value?.myPendingExplode) insertDialog.value = false
      break
    }
    case 'PRIVATE_INFO': {
      if (payload.future) {
        pendingFuture.value = payload.future as EkCard[]
        const names = pendingFuture.value.map(cardName).join('、')
        ElMessage.info(`预见未来：接下来 3 张是 ${names || '未知'}`)
      }
      if (payload.stolen) {
        const from = payload.from as string ?? '对手'
        appendAction('system', `你从 ${from} 手里拿到 1 张牌`)
        ElMessage.success(`你从 ${from} 拿到一张 ${cardName(payload.stolen as EkCard)}`)
      }
      break
    }
    case 'ACTION_EVENT': {
      const who = (payload.playerName as string) ?? msg.playerName ?? '玩家'
      const effect = effectText(payload.effect as string)
      if (payload.action === 'PLAY_ACTION' || payload.action === 'PLAY_COMBO') {
        appendAction(who, `打出 ${payload.card ? cardName(payload.card as EkCard) : (payload.effect as string)}${effect ? `（${effect}）` : ''}`)
      } else if (payload.action === 'DEFUSE') {
        appendAction(who, '拆弹成功，把爆炸猫插回牌堆')
      } else if (payload.explodedSeatNo) {
        const out = snapshot.value?.players.find((p) => p.seatNo === payload.explodedSeatNo)
        appendAction('system', `${out?.name ?? '玩家'} 摸到爆炸猫，出局了`)
      } else if (payload.action === 'DRAW') {
        appendAction(who, `摸了 ${payload.drawnCards ?? 1} 张牌`)
      }
      break
    }
    case 'GAME_OVER':
      rankings.value = (payload.rankings ?? []) as EkRank[]
      appendAction('system', '对局结束')
      // 后端 GAME_OVER 不带 room 状态，room.status 仍是 PLAYING，靠这里直接弹结算。
      if (!resultShown.value && rankings.value.length) {
        resultShown.value = true
        resultDialog.value = true
      }
      break
    case 'ACTION_REJECT': {
      const message = (payload.message as string) ?? '操作被拒绝'
      appendAction('system', message)
      ElMessage.warning(message)
      break
    }
    case 'CHAT':
      addChatMsg(msg.playerName ?? '?', (payload.text as string) ?? '')
      break
    case 'ROOM_CLOSED':
      markServerClosed()
      forgetLastRoom()
      ElMessage.warning(payload.reason ? `房间已关闭：${payload.reason}` : '房间已关闭')
      router.replace('/lobby')
      break
    default:
      break
  }
}

const { connected, replacedNotice, send, connect, markServerClosed } = useGameWebSocket({
  path: '/ws/ek',
  roomId: () => room.value?.roomId,
  playerName: () => myName.value,
  onMessage: handleMessage,
})

const { chatMessages, chatText, addChatMsg, sendChat } = useChat({
  send: (text) => send({ type: 'CHAT', payload: { text } }),
  scrollTarget: chatBox,
})

useRoomEntry({
  gameKey: 'explodingKittens',
  loginRedirect: (roomId) => `/exploding-kittens/${roomId}`,
  fetchRoom: api.getRoom,
  isValid: (data) => !!data.room,
  applyRoom: (data) => adoptRoom(data.room),
  playerName: myName,
  connect,
})

const status = computed(() => room.value?.status ?? 'WAITING')
const mySeat = computed(() => room.value?.mySeatNo ?? null)
const isHost = computed(() => !!room.value && room.value.hostName === myName.value)
const currentSeat = computed(() => snapshot.value?.currentSeatNo ?? null)
const phase = computed(() => snapshot.value?.phase ?? 'WAITING')
const myTurn = computed(() => currentSeat.value != null && currentSeat.value === mySeat.value)
const myPendingExplode = computed(() => snapshot.value?.myPendingExplode ?? false)
const alive = computed(() => snapshot.value?.players.find((p) => p.seatNo === mySeat.value)?.alive ?? false)

const STATUS_TEXT: Record<string, string> = {
  WAITING: '等待中', PLAYING: '对局中', FINISHED: '已结束', CLOSED: '已关闭',
}
const statusText = computed(() => STATUS_TEXT[status.value] ?? '—')
const seatedCount = computed(() => room.value?.seats.filter((s) => !!s.name).length ?? 0)
/** 排名一到位就弹结算（GAME_OVER 实时到达或中途进房由快照回填），同一局只弹一次；关闭后可从排名区手动再看。 */
watch(() => rankings.value.length, (n) => {
  if (n > 0 && !resultShown.value) {
    resultShown.value = true
    resultDialog.value = true
  }
})
const myRank = computed(() => rankings.value.find((r) => r.seatNo === mySeat.value) ?? null)
const currentPlayerName = computed(() =>
  snapshot.value?.players.find((p) => p.seatNo === currentSeat.value)?.name ?? '—',
)

/** 本人手牌：只从个性化快照里按 mySeat 取，绝不使用他人 hand */
const myHand = computed<EkCard[]>(() => {
  const me = snapshot.value?.players.find((p) => p.seatNo === mySeat.value)
  return me?.hand ?? []
})

/** 手牌固定序：拆弹猫 → 功能牌 → 普通猫按品种成组 → 其他。 */
const ACTION_ORDER: EkCardType[] = ['DEFUSE', 'SKIP', 'ATTACK', 'SEE_FUTURE', 'SHUFFLE', 'FERAL_CAT']
const CAT_ORDER = Object.keys(CAT_KIND_META)
function handSortKey(card: EkCard): number {
  if (card.type === 'DEFUSE') return 0
  const actionIdx = ACTION_ORDER.indexOf(card.type)
  if (actionIdx >= 0) return 1 + actionIdx * 10
  if (card.type === 'CAT') {
    const catIdx = CAT_ORDER.indexOf(card.catKind)
    return 100 + (catIdx >= 0 ? catIdx : CAT_ORDER.length)
  }
  return 999
}
const sortedHand = computed<EkCard[]>(() =>
  [...myHand.value].sort((a, b) => handSortKey(a) - handSortKey(b) || a.cardId.localeCompare(b.cardId)),
)

const opponents = computed(() =>
  (snapshot.value?.players ?? []).filter((p) => p.seatNo !== mySeat.value),
)
/** 牌堆左右分列显示对手，牌堆保持视觉中心。 */
const leftOpponents = computed(() => opponents.value.filter((_, i) => i % 2 === 0))
const rightOpponents = computed(() => opponents.value.filter((_, i) => i % 2 === 1))

interface LegendItem { glyph: string; color: string; name: string; desc: string }
/** 左侧竖向图例：功能牌（蓝）+ 猫牌组合（黄）。 */
const LEGEND_GROUPS: { title: string; items: LegendItem[] }[] = [
  {
    title: '功能牌效果',
    items: [
      { glyph: '⛔', color: FUNCTION_COLOR, name: '跳过', desc: '立即结束回合，不摸牌' },
      { glyph: '⚔️', color: FUNCTION_COLOR, name: '攻击', desc: '结束回合，下家摸牌数翻倍' },
      { glyph: '👁️', color: FUNCTION_COLOR, name: '预见未来', desc: '看牌库顶 3 张（仅你可见）' },
      { glyph: '🔀', color: FUNCTION_COLOR, name: '洗牌', desc: '重洗整个牌库' },
      { glyph: '🐾', color: FUNCTION_COLOR, name: '野猫', desc: '随机从一名对手手里偷 1 张' },
      { glyph: '🔧', color: DEFUSE_COLOR, name: '拆弹猫', desc: '摸到爆炸猫时抵消并插回牌堆' },
    ],
  },
  {
    title: '猫牌组合',
    items: [
      { glyph: '🐱', color: CAT_COLOR, name: '对子 / 三条', desc: '2 张同种 / 3 张同种猫，拿 1 张' },
      { glyph: '🎨', color: CAT_COLOR, name: '三不同 / 彩虹', desc: '3 种不同 / 5 种不同猫，拿 1 张' },
      { glyph: '🧩', color: CAT_COLOR, name: '葫芦', desc: '3 张同种 + 2 张同种，拿 1 张' },
    ],
  },
]

const canAct = computed(() => myTurn.value && phase.value === 'PLAY' && alive.value)
const canDraw = computed(() => canAct.value && !myPendingExplode.value)

const selectedCards = computed(() => myHand.value.filter((c) => selectedIds.value.includes(c.cardId)))
type SelectionKind = 'none' | 'action' | 'combo' | 'invalid'
interface SelectionAnalysis { kind: SelectionKind; text: string; enabled: boolean }

/** 与后端 EKBoard.classifyCombo 一致：2 同 / 3 同 / 3 不同 / 3+2 / 5 全不同。 */
function classifyCombo(cards: EkCard[]): string | null {
  if (cards.length < 2 || cards.some((c) => c.type !== 'CAT')) return null
  const counts = new Map<string, number>()
  for (const c of cards) counts.set(c.catKind, (counts.get(c.catKind) ?? 0) + 1)
  const sizes = [...counts.values()].sort((a, b) => a - b)
  const n = cards.length
  if (n === 2 && sizes.length === 1) return 'PAIR'
  if (n === 3 && sizes.length === 1) return 'TRIPLE'
  if (n === 3 && sizes.length === 3) return 'RUN'
  if (n === 5 && sizes.length === 2 && sizes[0] === 2 && sizes[1] === 3) return 'FULL_HOUSE'
  if (n === 5 && sizes.length === 5) return 'RAINBOW'
  return null
}

/** 自动分析当前选牌，决定唯一的「出牌」按钮该做什么。 */
const selection = computed<SelectionAnalysis>(() => {
  if (myPendingExplode.value) return { kind: 'invalid', text: '先完成拆弹，再出牌', enabled: false }
  if (!selectedIds.value.length) return { kind: 'none', text: '点击手牌选择要打出的牌', enabled: false }
  if (!canAct.value) return { kind: 'invalid', text: '当前不是你的回合', enabled: false }
  const cards = selectedCards.value
  if (cards.length !== selectedIds.value.length) {
    return { kind: 'invalid', text: '选择已失效，请重新选牌', enabled: false }
  }
  if (cards.length === 1) {
    const c = cards[0]!
    if (c.type === 'CAT') return { kind: 'invalid', text: '单张猫牌不能出，选 ≥2 张组成组合', enabled: false }
    if (c.type === 'EXPLODING_KITTEN') return { kind: 'invalid', text: '爆炸猫不能主动打出', enabled: false }
    if (c.type === 'DEFUSE') return { kind: 'invalid', text: '拆弹猫只在拆弹时使用', enabled: false }
    return { kind: 'action', text: `打出 ${cardName(c)}`, enabled: true }
  }
  const combo = classifyCombo(cards)
  if (!combo) {
    return { kind: 'invalid', text: '这组猫牌不成组合：需要 2 同 / 3 同 / 3 不同 / 3+2 / 5 不同', enabled: false }
  }
  return { kind: 'combo', text: `${COMBO_NAME[combo]} · 从对手手里拿 1 张`, enabled: true }
})

function toggleSelect(cardId: string): void {
  if (!canAct.value) return
  const idx = selectedIds.value.indexOf(cardId)
  if (idx >= 0) selectedIds.value.splice(idx, 1)
  else selectedIds.value.push(cardId)
  pickingComboTarget.value = false
}

function clearSelect(): void {
  selectedIds.value = []
  pickingComboTarget.value = false
}

/** 组合拿牌可选目标：存活的对手 */
const comboTargets = computed(() => opponents.value.filter((p) => p.alive))

/** 唯一出牌按钮：根据选牌自动分派功能牌或猫卡组合。 */
function playSelected(): void {
  const s = selection.value
  if (!s.enabled) {
    if (s.kind === 'invalid') ElMessage.warning(s.text)
    return
  }
  if (s.kind === 'action') {
    const card = selectedCards.value[0]!
    if (send({ type: 'PLAY_ACTION', payload: { cardId: card.cardId } })) clearSelect()
    return
  }
  if (s.kind === 'combo') {
    if (!comboTargets.value.length) {
      ElMessage.warning('没有可以拿牌的对手')
      return
    }
    if (comboTargets.value.length === 1) {
      playComboTo(comboTargets.value[0].seatNo)
      return
    }
    pickingComboTarget.value = !pickingComboTarget.value
  }
}

/** 点击某个目标玩家按钮：正式打出组合。 */
function playComboTo(targetSeatNo: number): void {
  if (selection.value.kind !== 'combo' || !comboTargets.value.some((p) => p.seatNo === targetSeatNo)) return
  if (send({ type: 'PLAY_COMBO', payload: { cardIds: [...selectedIds.value], targetSeatNo } })) {
    clearSelect()
  }
}

function draw(): void {
  if (!canDraw.value) return
  selectedIds.value = []
  send({ type: 'END_TURN', payload: {} })
}

/** 炸弹只会待在牌堆顶 10 张内，拆弹插回也限定这个范围。 */
const insertMax = computed(() => Math.min(10, (snapshot.value?.drawPileSize ?? 0) + 1))

function confirmDefuse(): void {
  const defuse = myHand.value.find((c) => c.type === 'DEFUSE')
  if (!defuse) {
    ElMessage.warning('手里没有拆弹猫')
    return
  }
  if (insertPosition.value < 1 || insertPosition.value > insertMax.value) {
    ElMessage.warning(`插回位置须在 1 ~ ${insertMax.value} 之间`)
    return
  }
  if (send({ type: 'DEFUSE', payload: { cardId: defuse.cardId, position: insertPosition.value } })) {
    insertDialog.value = false
  }
}

function startGame(): void {
  send({ type: 'START_GAME', payload: {} })
}

function takeSeat(seatNo: number): void {
  void api.takeSeat(room.value!.roomId, myName.value, seatNo).then((data) => {
    if (data.success && data.room) adoptRoom(data.room)
    else ElMessage.warning(data.error ?? '入座失败')
  })
}

function standUp(): void {
  void api.standUp(room.value!.roomId, myName.value).then((data) => {
    if (data.success && data.room) adoptRoom(data.room)
  })
}

function backToLobby(): void {
  router.push('/lobby')
}

async function dissolveRoom(): Promise<void> {
  try {
    await ElMessageBox.confirm('解散后所有玩家将返回大厅，对局不会保存。确定解散吗？', '解散房间', {
      type: 'warning', confirmButtonText: '解散', cancelButtonText: '取消',
    })
  } catch {
    return
  }
  send({ type: 'DISSOLVE_ROOM', payload: {} })
}

async function copyRoomId(): Promise<void> {
  if (!room.value) return
  if (await copyText(room.value.roomId)) ElMessage.success('房间号已复制')
  else ElMessage.error('复制失败，请手动复制')
}

onMounted(() => { /* 无定时器需求 */ })
onBeforeUnmount(() => { /* 无定时器需求 */ })
</script>

<template>
  <div class="ek-page">
    <header class="room-bar">
      <div class="bar-left">
        <span class="room-id">房间号：<strong>{{ room?.roomId ?? '...' }}</strong></span>
        <el-button size="small" @click="copyRoomId">📋 复制</el-button>
      </div>
      <div class="bar-center">
        <span class="conn">
          <i class="dot" :class="{ on: connected }"></i>{{ connected ? '已连接' : '重连中' }}
        </span>
        <span class="round-info">{{ statusText }}</span>
        <el-button size="small" plain @click="router.push('/rules/explodingKittens')">📖 规则</el-button>
      </div>
      <div class="bar-right">
        <el-button size="small" plain @click="goBackOrLobby(router)">⬅ 返回</el-button>
        <el-button size="small" plain @click="backToLobby">回到大厅</el-button>
        <el-button v-if="isHost" size="small" type="danger" plain @click="dissolveRoom">🗑 解散</el-button>
      </div>
    </header>

    <div v-if="replacedNotice" class="banner">
      已在其他标签页打开同一房间，本页停止重连。
      <button type="button" class="link" @click="router.go(0)">重新进入</button>
    </div>

    <!-- 行动顺序：页眉下方，居中 -->
    <div v-if="status !== 'WAITING' && snapshot?.players.length" class="player-flow">
      <span class="flow-title">行动顺序</span>
      <ol class="flow-steps">
        <li v-for="p in [...snapshot.players].sort((a, b) => a.seatNo - b.seatNo)" :key="p.seatNo"
            class="flow-step" :class="{ current: currentSeat === p.seatNo, mine: p.seatNo === mySeat, dead: !p.alive }">
          <span class="flow-name">{{ p.name }}<small v-if="p.seatNo === mySeat">（我）</small></span>
          <span class="flow-cards">{{ p.alive ? p.cardCount + ' 张' : '💀 出局' }}</span>
        </li>
      </ol>
      <span class="flow-now">当前：{{ currentPlayerName }} · 待摸 {{ snapshot?.pendingDrawCount ?? 1 }} 张</span>
    </div>

    <main v-if="room" class="main">
      <!-- 等待开局 -->
      <section v-if="status === 'WAITING'" class="waiting">
        <div class="waiting-head">
          <h2>爆炸猫 · 等待开局</h2>
          <p class="hint">2-5 人 · 摸牌赌命 · 摸到爆炸猫除非有拆弹猫否则出局</p>
        </div>
        <div class="seat-grid">
          <button v-for="seat in room.seats" :key="seat.seatNo" type="button" class="seat-card"
                  :class="{ occupied: !!seat.name, mine: seat.name === myName, free: !seat.name }"
                  @click="seat.name === myName ? standUp() : takeSeat(seat.seatNo)">
            <div class="seat-no">{{ seat.seatNo }} 号位</div>
            <template v-if="seat.name">
              <div class="seat-player">
                {{ seat.name }}
                <span v-if="seat.name === room.hostName" class="host-badge">房主</span>
                <span v-if="seat.afk" class="afk-tag">💤 待机</span>
              </div>
              <div class="seat-conn" :class="seat.online ? 'on' : 'off'">{{ seat.online ? '在线' : '离线' }}</div>
              <div v-if="seat.name === myName" class="seat-tip">点击起身</div>
            </template>
            <template v-else>
              <div class="seat-player">空位</div>
              <div class="seat-conn">点击入座</div>
            </template>
          </button>
        </div>
        <div class="waiting-ops">
          <button v-if="isHost" class="primary" type="button" :disabled="seatedCount < 2" @click="startGame">
            开始对局（至少 2 人）
          </button>
          <p v-else class="hint">等待房主 {{ room.hostName }} 开局</p>
        </div>
      </section>

      <!-- 对局中：左图例 / 中（牌堆 → 手牌）/ 右日志聊天 -->
      <section v-else class="playing">
        <!-- 左栏：竖向图例 -->
        <aside class="col-legend legend">
          <div class="legend-title">玩法图例</div>
          <div v-for="group in LEGEND_GROUPS" :key="group.title" class="legend-group">
            <div class="legend-group-title">{{ group.title }}</div>
            <div v-for="item in group.items" :key="item.name" class="legend-row">
              <span class="legend-badge" :style="{ '--lg': item.color }">{{ item.glyph }}</span>
              <span class="legend-copy"><b>{{ item.name }}</b><small>{{ item.desc }}</small></span>
            </div>
          </div>
        </aside>

        <!-- 中栏：行动顺序下方依次是摸牌堆、手牌区 -->
        <div class="col-table">
          <div class="table-zone">
            <div class="opponent-side">
              <span v-for="p in leftOpponents" :key="p.seatNo" class="opponent"
                    :class="{ active: currentSeat === p.seatNo, dead: !p.alive }"
                    :style="{ '--seat': whoColor(p.name) }">
                {{ p.name }}<small v-if="!p.alive">出局</small>
                <b v-else>🂠 {{ p.cardCount }}</b>
              </span>
            </div>

            <div class="draw-pile">
              <span class="pile-label">摸牌堆</span>
              <button type="button" class="pile-btn" :disabled="!canDraw" @click="draw">
                <span class="pile-count">{{ snapshot?.drawPileSize ?? 0 }}</span>
              </button>
              <span class="pile-draw">本回合待摸 <b>{{ snapshot?.pendingDrawCount ?? 1 }}</b> 张</span>
              <span class="pile-hint" :class="{ ready: canDraw }">
                {{ myPendingExplode ? '先拆弹！' : canDraw ? '点这里摸牌并结束行动' : '等待回合 / 可先出牌' }}
              </span>
            </div>

            <div class="opponent-side">
              <span v-for="p in rightOpponents" :key="p.seatNo" class="opponent"
                    :class="{ active: currentSeat === p.seatNo, dead: !p.alive }"
                    :style="{ '--seat': whoColor(p.name) }">
                {{ p.name }}<small v-if="!p.alive">出局</small>
                <b v-else>🂠 {{ p.cardCount }}</b>
              </span>
            </div>
          </div>

          <div v-if="pendingFuture.length" class="future-box">
            预见未来（仅你可见）：
            <span v-for="(c, i) in pendingFuture" :key="i" class="future-card">{{ cardName(c) }}</span>
            <button class="link" type="button" @click="pendingFuture = []">收起</button>
          </div>

          <!-- 组合目标：按钮选择，不输数字；位于手牌区之外 -->
          <div v-if="pickingComboTarget" class="combo-targets">
            <span class="targets-title">选一位玩家拿 1 张牌：</span>
            <button v-for="p in comboTargets" :key="p.seatNo" type="button" class="target-btn"
                    @click="playComboTo(p.seatNo)">
              {{ p.seatNo }}号 {{ p.name }} · {{ p.cardCount }}张
            </button>
            <button type="button" class="target-btn cancel" @click="pickingComboTarget = false">取消</button>
          </div>

          <!-- 手牌区：只有一个「出牌」按钮，动作由选牌自动分析 -->
          <div class="hand-zone">
            <div class="hand-head">
              <span>我的手牌（{{ myHand.length }}）</span>
              <span v-if="!alive" class="dead-tip">你已出局，可继续观战</span>
              <span v-else-if="myPendingExplode" class="danger-tip">💥 摸到爆炸猫！请拆弹</span>
              <span v-else-if="!myTurn" class="hint">等待回合</span>
            </div>
            <div class="hand-cards">
              <button v-for="card in sortedHand" :key="card.cardId" type="button" class="hand-card"
                      :class="{ selected: selectedIds.includes(card.cardId) }"
                      :style="{ '--card': cardVisual(card).color }"
                      :disabled="!canAct"
                      @click="toggleSelect(card.cardId)">
                <span class="card-glyph">{{ cardVisual(card).glyph }}</span>
                <span class="card-name">{{ cardVisual(card).name }}</span>
                <span v-if="selectedIds.includes(card.cardId)" class="check">✓</span>
              </button>
            </div>
            <div v-if="!myHand.length" class="empty-hand">手牌为空</div>

            <div class="play-bar">
              <div class="selection-copy" :class="{ invalid: selection.kind === 'invalid' }">
                {{ selection.text }}
              </div>
              <button class="play-btn" type="button" :disabled="!selection.enabled" @click="playSelected">出牌</button>
            </div>
          </div>

          <!-- 终局 -->
          <div v-if="status === 'FINISHED' && rankings.length" class="result">
            <h3>🏆 {{ rankings[0]?.name }} 获胜
              <button class="link" type="button" @click="resultDialog = true">查看排名弹窗</button>
            </h3>
            <ol>
              <li v-for="r in rankings" :key="r.seatNo" :class="{ mine: r.seatNo === mySeat }">
                <span class="rank">第 {{ r.rank }} 名</span>
                <span class="rname">{{ r.name }}<small v-if="r.seatNo === mySeat">（我）</small></span>
              </li>
            </ol>
          </div>
        </div>

        <!-- 右栏：播报 / 聊天 -->
        <aside class="col-right side">
          <div class="log-title">对局播报</div>
          <div class="log-list">
            <div v-for="(l, i) in actionLogs" :key="i" class="log-line">
              <b :style="{ color: whoColor(l.who) }">{{ l.who }}</b> {{ l.text }}
            </div>
            <div v-if="!actionLogs.length" class="hint">暂无播报</div>
          </div>
          <div class="chat-title">聊天</div>
          <div ref="chatBox" class="chat-list">
            <div v-for="(m, i) in chatMessages" :key="i" class="chat-line">
              <b :style="{ color: whoColor(m.who) }">{{ m.who }}</b>：{{ m.text }}
            </div>
          </div>
          <form class="chat-form" @submit.prevent="sendChat">
            <input v-model="chatText" type="text" placeholder="说点什么…" maxlength="120" />
            <el-button size="small" type="primary" native-type="submit">发送</el-button>
          </form>
        </aside>
      </section>
    </main>

    <!-- 拆弹插回弹窗 -->
    <el-dialog v-model="insertDialog" title="💥 拆弹！选择爆炸猫插回位置" width="420px" :close-on-click-modal="false" :show-close="false">
      <p class="dialog-hint">你摸到了爆炸猫，使用拆弹猫抵消它。请选择把它插回牌堆的位置（只能放前 10 张）：</p>
      <div class="insert-control">
        <el-button size="small" @click="insertPosition = Math.max(1, insertPosition - 1)">−</el-button>
        <el-input-number v-model="insertPosition" :min="1" :max="insertMax" size="small" controls-position="right" />
        <el-button size="small" @click="insertPosition = Math.min(insertMax, insertPosition + 1)">＋</el-button>
        <span class="hint">可选 {{ insertMax }} 个位置；1 = 最顶（下一位很可能摸到）</span>
      </div>
      <template #footer>
        <el-button type="danger" @click="confirmDefuse">确认拆弹并插回</el-button>
      </template>
    </el-dialog>

    <!-- 对局结束：胜负与最终排名弹窗 -->
    <el-dialog v-model="resultDialog" title="🏆 对局结束" width="440px" :close-on-click-modal="false" destroy-on-close>
      <div v-if="rankings.length" class="result-modal">
        <div class="champion">
          <span class="crown">👑</span>
          <div>
            <b>{{ rankings[0]?.name }}</b>
            <small>本局获胜者</small>
          </div>
        </div>
        <div v-if="myRank" class="my-outcome" :class="{ win: myRank.rank === 1 }">
          {{ myRank.rank === 1 ? '🎉 你赢了！' : `你出局了，第 ${myRank.rank} 名` }}
        </div>
        <div class="result-sub">最终排名</div>
        <ol class="result-list">
          <li v-for="(r, i) in rankings" :key="r.seatNo"
              :style="{ animationDelay: (0.22 + i * 0.07) + 's' }"
              :class="{ mine: r.seatNo === mySeat, winner: r.rank === 1 }">
            <span class="rank">第 {{ r.rank }} 名</span>
            <span class="rname">{{ r.name }}<small v-if="r.seatNo === mySeat">（我）</small></span>
            <span class="outcome">{{ r.rank === 1 ? '🏆 胜者' : '💀 出局' }}</span>
          </li>
        </ol>
      </div>
      <template #footer>
        <el-button @click="resultDialog = false">关闭</el-button>
        <el-button type="primary" @click="backToLobby">返回大厅</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.ek-page { min-height: 100vh; padding: 12px 18px 24px; background: var(--bg, #f6f7f9); color: var(--ink, #222); }
.room-bar { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 8px 12px; border-radius: 10px; background: #fff; box-shadow: 0 1px 4px rgba(0,0,0,.06); flex-wrap: wrap; }
.bar-left, .bar-center, .bar-right { display: flex; align-items: center; gap: 8px; }
.conn { display: inline-flex; align-items: center; gap: 5px; }
.dot { width: 8px; height: 8px; border-radius: 50%; background: #bbb; &.on { background: #27ae60; } }
.round-info { font-weight: 600; }
.banner { margin: 10px 0; padding: 8px 12px; background: #fff3cd; color: #856404; border-radius: 8px; }
.link { background: none; border: none; color: #2980b9; cursor: pointer; text-decoration: underline; }
.main { margin-top: 14px; }

.player-flow { background: #fff; border-radius: 10px; padding: 10px 14px; margin-bottom: 12px; display: flex; align-items: center; justify-content: center; gap: 12px; flex-wrap: wrap; text-align: center; }
.flow-title { font-weight: 700; }
.flow-steps { display: flex; gap: 6px; list-style: none; margin: 0; padding: 0; flex-wrap: wrap; }
.flow-step { display: flex; flex-direction: column; padding: 4px 10px; border-radius: 8px; border: 1px solid #e0e0e0; font-size: 13px; min-width: 78px; }
.flow-step.current { border-color: #c0392b; background: #fdecea; }
.flow-step.mine { box-shadow: inset 0 0 0 1px #2980b9; }
.flow-step.dead { opacity: .45; text-decoration: line-through; }
.flow-cards { color: var(--muted, #777); font-size: 12px; }
.flow-now { font-size: 13px; color: var(--muted, #666); }

.waiting { background: #fff; border-radius: 12px; padding: 20px; display: flex; flex-direction: column; align-items: center; text-align: center; }
.waiting-head { max-width: 680px; }
.waiting-head h2 { margin: 0 0 4px; }
.hint { color: var(--muted, #777); font-size: 13px; }
.seat-grid { display: flex; flex-wrap: wrap; justify-content: center; gap: 12px; margin: 18px 0; width: 100%; }
.seat-card { flex: 0 0 150px; padding: 14px 10px; border-radius: 10px; border: 2px dashed #ccc; background: #fafafa; cursor: pointer; text-align: center; }
.seat-card.occupied { border-style: solid; border-color: #2980b9; background: #eef6fb; }
.seat-card.mine { border-color: #27ae60; background: #eafaf1; }
.seat-no { font-weight: 700; margin-bottom: 8px; }
.seat-tip { font-size: 12px; color: #27ae60; margin-top: 6px; }
.host-badge { display: inline-block; margin-left: 4px; padding: 1px 6px; border-radius: 8px; font-size: 10px; color: var(--color-primary, #2980b9); border: 1px solid var(--color-primary, #2980b9); vertical-align: middle; }
.afk-tag { display: inline-block; margin-left: 4px; padding: 1px 6px; font-size: 10px; font-weight: 600; color: #b8860b; background: rgba(241,196,15,.16); border: 1px solid rgba(241,196,15,.4); border-radius: 8px; vertical-align: middle; white-space: nowrap; }
.afk-tag { background: #999; }
.seat-conn { font-size: 12px; margin-top: 4px; &.on { color: #27ae60; } &.off { color: #999; } }
.waiting-ops { text-align: center; }
button.primary { padding: 10px 26px; font-size: 15px; border: none; border-radius: 8px; background: #c0392b; color: #fff; cursor: pointer; &:disabled { background: #ccc; cursor: not-allowed; } }

.playing { display: grid; grid-template-columns: 220px minmax(0, 1fr) 300px; gap: 14px; align-items: start; }
.col-legend { background: #fff; border-radius: 12px; padding: 12px; position: sticky; top: 12px; max-height: calc(100vh - 24px); overflow-y: auto; }
.legend-title { font-weight: 700; padding-bottom: 8px; border-bottom: 1px solid #eee; }
.legend-group { margin-top: 10px; }
.legend-group-title { font-size: 12px; font-weight: 700; color: var(--muted, #777); margin-bottom: 6px; }
.legend-row { display: flex; gap: 8px; align-items: flex-start; padding: 5px 0; border-bottom: 1px dashed #f0f0f0; }
.legend-badge { flex: 0 0 32px; height: 32px; display: inline-flex; align-items: center; justify-content: center; border: 1px solid var(--lg, #ccc); border-radius: 8px; background: #fff; font-size: 17px; }
.legend-copy { display: flex; flex-direction: column; line-height: 1.35; min-width: 0; }
.legend-copy b { font-size: 12px; }
.legend-copy small { font-size: 11px; color: var(--muted, #777); }
.col-table { background: #fff; border-radius: 12px; padding: 14px; min-width: 0; display: flex; flex-direction: column; gap: 12px; }
.col-right { min-height: 420px; }
@media (max-width: 1280px) { .playing { grid-template-columns: 190px minmax(0, 1fr) 260px; } }
@media (max-width: 1000px) { .playing { grid-template-columns: minmax(0, 1fr) 280px; } .col-legend { grid-column: 1 / -1; position: static; max-height: none; } }
@media (max-width: 700px) { .playing { grid-template-columns: 1fr; } .table-zone { grid-template-columns: 1fr; } .opponent-side, .opponent-side:last-child { align-items: center; } }

.table-zone { display: grid; grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr); gap: 12px; align-items: center; padding: 12px; border-radius: 12px; background: #fbfbfc; }
.opponent-side { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; min-width: 0; }
.opponent-side:last-child { align-items: flex-end; }
.opponent { padding: 6px 10px; border-radius: 18px; background: var(--seat, #eee); color: #fff; font-size: 12px; max-width: 100%; }
.opponent.active { outline: 3px solid #f0b429; }
.opponent.dead { opacity: .45; text-decoration: line-through; }
.opponent small { margin-left: 4px; }
.opponent b { margin-left: 6px; }
.draw-pile { display: flex; flex-direction: column; align-items: center; gap: 6px; }
.pile-label { font-size: 12px; color: var(--muted, #777); font-weight: 700; }
.pile-btn { width: 92px; height: 128px; border-radius: 12px; border: 3px solid #c0392b; background: repeating-linear-gradient(45deg, #c0392b, #c0392b 8px, #a93226 8px, #a93226 16px); color: #fff; font-size: 26px; font-weight: 800; cursor: pointer; box-shadow: 0 3px 8px rgba(0,0,0,.2); &:disabled { opacity: .55; cursor: not-allowed; } }
.pile-draw { font-size: 12px; color: #555; }
.pile-draw b { color: #c0392b; font-size: 14px; }
.pile-hint { font-size: 12px; color: var(--muted, #777); &.ready { color: #c0392b; font-weight: 700; } }
.future-box { padding: 10px; background: #eaf4fb; border-radius: 8px; font-size: 13px; }
.future-card { display: inline-block; padding: 2px 8px; margin: 0 4px; border-radius: 6px; background: #fff; border: 1px solid #2980b9; }

.hand-zone { border-top: 1px solid #f0f0f0; padding-top: 12px; }
.hand-head { display: flex; align-items: center; gap: 12px; font-weight: 600; margin-bottom: 10px; flex-wrap: wrap; }
.danger-tip { color: #c0392b; font-weight: 700; }
.dead-tip { color: #999; }
.hand-cards { display: flex; gap: 8px; flex-wrap: wrap; min-height: 120px; align-items: flex-start; }
.hand-card { position: relative; width: 88px; min-height: 112px; border-radius: 10px; border: 2px solid var(--card, #888); background: #fff; cursor: pointer; padding: 8px 4px; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 6px; transition: transform .1s; }
.hand-card:disabled { opacity: .5; cursor: not-allowed; }
.hand-card:not(:disabled):hover { transform: translateY(-3px); }
.hand-card.selected { outline: 3px solid #f0b429; transform: translateY(-6px); }
.card-glyph { font-size: 32px; line-height: 1.1; }
.card-name { font-size: 12px; text-align: center; color: #444; font-weight: 600; }
.check { position: absolute; top: -8px; right: -8px; width: 20px; height: 20px; border-radius: 50%; background: #f0b429; color: #fff; font-size: 13px; line-height: 20px; }
.empty-hand { color: #999; padding: 20px; }
.play-bar { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; margin-top: 14px; padding: 10px 12px; border-radius: 10px; background: #f8f9fb; }
.selection-copy { font-size: 13px; color: #333; &.invalid { color: #c0392b; } }
.play-btn { padding: 9px 28px; border: none; border-radius: 8px; background: #c0392b; color: #fff; font-weight: 700; cursor: pointer; &:disabled { background: #ccc; cursor: not-allowed; } }

.combo-targets { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 10px; border-radius: 8px; background: #f4effb; border: 1px solid #d9c8ef; }
.targets-title { font-size: 13px; font-weight: 600; color: #6c4b96; }
.target-btn { padding: 6px 12px; border: 1px solid #8e5cc7; border-radius: 16px; background: #8e5cc7; color: #fff; font-size: 12px; cursor: pointer; &:hover { background: #7a49b3; } &.cancel { background: #fff; color: #777; border-color: #ccc; } }

.result { margin-top: 18px; padding: 14px; border-radius: 10px; background: #fffbea; }
.result h3 { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.result ol { list-style: none; padding: 0; display: flex; flex-direction: column; gap: 6px; }
.result li { display: flex; gap: 12px; padding: 6px 10px; border-radius: 6px; background: #fff; }
.result li.mine { background: #f2f7ff; box-shadow: inset 3px 0 0 #2980b9; }
.rank { font-weight: 700; }

.result-modal { text-align: center; }
@keyframes ek-rise { from { opacity: 0; transform: translateY(12px); } to { opacity: 1; transform: translateY(0); } }
@keyframes ek-crown-in { from { opacity: 0; transform: scale(.6) rotate(-18deg); } to { opacity: 1; transform: scale(1) rotate(0); } }
@keyframes ek-crown-float { 0%, 100% { transform: translateY(0); } 50% { transform: translateY(-4px); } }
.champion { display: flex; align-items: center; justify-content: center; gap: 10px; padding: 14px; border-radius: 14px; background: linear-gradient(135deg, #fff8e1, #ffe6a0); box-shadow: 0 6px 18px rgba(224, 170, 40, .25); animation: ek-rise .5s ease-out both; }
.champion .crown { font-size: 40px; display: inline-block; animation: ek-crown-in .6s cubic-bezier(.2, .9, .3, 1.3) .1s both, ek-crown-float 2.6s ease-in-out .8s infinite; }
.champion div { display: flex; flex-direction: column; text-align: left; }
.champion b { font-size: 20px; }
.champion small { font-size: 12px; color: #8a6d1f; }
.my-outcome { margin-top: 12px; padding: 9px; border-radius: 8px; background: #f5f6f8; color: #777; font-weight: 700; animation: ek-rise .45s ease-out .12s both; }
.my-outcome.win { background: #eafaf1; color: #27ae60; }
.result-sub { margin: 16px 0 8px; font-size: 13px; font-weight: 700; color: var(--muted, #777); animation: ek-rise .45s ease-out .18s both; }
.result-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 6px; max-height: 260px; overflow-y: auto; }
.result-list li { display: flex; align-items: center; gap: 10px; padding: 9px 12px; border-radius: 9px; background: #f8f9fb; animation: ek-rise .42s ease-out both; }
.result-list li.winner { background: linear-gradient(90deg, #fff8e1, #fffdf5); box-shadow: inset 3px 0 0 #f5c542; }
.result-list li.mine { background: linear-gradient(90deg, #eef4ff, #f8fbff); box-shadow: inset 3px 0 0 #2980b9; }
.result-list li.winner.mine { background: linear-gradient(90deg, #fff6e0, #f2f7ff); box-shadow: inset 3px 0 0 #f5c542, inset 6px 0 0 #2980b9; }
.result-list .rank { font-weight: 700; }
.result-list .rname { flex: 1; text-align: left; }
.result-list .outcome { font-size: 12px; color: #888; }
@media (prefers-reduced-motion: reduce) {
  .result-modal .champion, .result-modal .champion .crown, .result-modal .my-outcome, .result-modal .result-sub, .result-modal .result-list li { animation: none; }
}

.side { background: #fff; border-radius: 12px; padding: 12px; display: flex; flex-direction: column; min-height: 420px; }
.log-title, .chat-title { font-weight: 700; padding-bottom: 6px; border-bottom: 1px solid #eee; }
.chat-title { margin-top: 12px; }
.log-list, .chat-list { flex: 1; overflow-y: auto; font-size: 13px; padding: 6px 0; min-height: 120px; max-height: 260px; }
.log-line, .chat-line { padding: 2px 0; }
.chat-form { display: flex; gap: 6px; margin-top: 6px; }
.chat-form input { flex: 1; border: 1px solid #ddd; border-radius: 6px; padding: 6px 8px; }
.dialog-hint { line-height: 1.6; }
.insert-control { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
</style>
