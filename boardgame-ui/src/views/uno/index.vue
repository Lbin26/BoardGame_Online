<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import * as api from '@/api/uno'
import type { UnoCard, UnoColor, UnoRank, UnoRoomInfo, UnoSnapshot } from '@/api/uno'
import { useChat, type ChatMessage } from '@/composables/useChat'
import { useGameWebSocket } from '@/composables/useGameWebSocket'
import { forgetLastRoom } from '@/composables/useLastRoom'
import { useRoomEntry } from '@/composables/useRoomEntry'
import { copyText } from '@/utils/clipboard'
import { goBackOrLobby } from '@/utils/navigation'

const router = useRouter()

const room = ref<UnoRoomInfo | null>(null)
const snapshot = ref<UnoSnapshot | null>(null)
const rankings = ref<UnoRank[]>([])
const myName = ref('')
const chosenColor = ref<UnoColor | null>(null)
const pendingWild = ref<UnoCard | null>(null)
type SortMode = 'default' | 'color' | 'type'
const sortMode = ref<SortMode>('default')
const nowMs = ref(Date.now())
const chatBox = ref<HTMLElement | null>(null)
const actionLogs = ref<ChatMessage[]>([])
/** 抓喊已发出、等待服务端罚牌广播，避免连点重复发消息 */
const catchPending = ref(false)
let clockTimer: ReturnType<typeof setInterval> | null = null

const COLOR_META: Record<string, { name: string; hex: string }> = {
  RED: { name: '红', hex: '#d94f45' },
  YELLOW: { name: '黄', hex: '#e0a928' },
  GREEN: { name: '绿', hex: '#3f9e5c' },
  BLUE: { name: '蓝', hex: '#3d7fd6' },
  WILD: { name: '万能', hex: '#333' },
}
const COLOR_CHOICES: UnoColor[] = ['RED', 'YELLOW', 'GREEN', 'BLUE']
const COLOR_ORDER: Record<UnoColor, number> = { RED: 0, YELLOW: 1, GREEN: 2, BLUE: 3, WILD: 4 }
const TYPE_ORDER: Record<UnoCard['type'], number> = { SKIP: 0, REVERSE: 1, DRAW2: 2, WILD: 3, WILD_DRAW4: 4, NUMBER: 5 }
const EFFECT_TEXT: Record<string, string> = {
  SKIP: '跳过', REVERSE: '反转', DRAW2: '罚抽 2 张', WILD_DRAW4: '罚抽 4 张',
}
/** 聊天/播报里按座位取一个稳定的名字颜色 */
const SEAT_COLORS = ['#d94f45', '#3d7fd6', '#e0a928', '#3f9e5c', '#8e5cc7', '#d97d3a']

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

function describeCard(card: UnoCard | null | undefined): string {
  if (!card) return '一张牌'
  const color = COLOR_META[card.color]?.name ?? ''
  return `${color}${typeLabel(card)}`
}

function colorHex(color: string | null | undefined): string {
  return COLOR_META[color ?? 'WILD']?.hex ?? '#888'
}

function typeLabel(card: UnoCard): string {
  switch (card.type) {
    case 'SKIP': return '跳过'
    case 'REVERSE': return '反转'
    case 'DRAW2': return '+2'
    case 'WILD': return '万能'
    case 'WILD_DRAW4': return '+4'
    default: return String(card.number)
  }
}

/** 牌面中央图案：数字显示数字，功能牌显示对应符号 */
function cardGlyph(card: UnoCard): string {
  switch (card.type) {
    case 'SKIP': return '⊘'
    case 'REVERSE': return '⇄'
    default: return card.type === 'NUMBER' ? String(card.number) : '★'
  }
}

function adoptRoom(next: UnoRoomInfo | null | undefined): void {
  if (!next) return
  room.value = {
    ...next,
    mySeatNo:
      next.mySeatNo ??
      next.seats.find((s) => s.name === myName.value)?.seatNo ??
      room.value?.mySeatNo ??
      null,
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
      adoptRoom(payload.room as UnoRoomInfo | null)
      if (payload.snapshot) snapshot.value = payload.snapshot as UnoSnapshot
      break
    case 'GAME_START':
      adoptRoom(payload.room as UnoRoomInfo | null)
      rankings.value = []
      pendingWild.value = null
      actionLogs.value = []
      appendAction('system', '对局开始')
      break
    case 'STATE_SYNC':
      // 服务端按收件人个性化下发：这里绝不与其他玩家共享这份数据
      snapshot.value = payload as unknown as UnoSnapshot
      syncMySeat()
      // 抓喊成功后服务端会清空 pendingUno，据此解锁防重状态
      if (!snapshot.value?.pendingUno) catchPending.value = false
      break
    case 'CARD_PLAYED': {
      const who = (payload.playerName as string) ?? msg.playerName ?? '玩家'
      const card = payload.card as UnoCard | undefined
      const effect = EFFECT_TEXT[payload.effect as string] ?? ''
      appendAction(who, `打出 ${describeCard(card)}${effect ? `（${effect}）` : ''}`)
      break
    }
    case 'CARD_DRAWN': {
      const who = (payload.playerName as string) ?? msg.playerName ?? '玩家'
      appendAction(who, `摸了 ${payload.count ?? 1} 张牌`)
      break
    }
    case 'UNO_WINDOW':
      appendAction((payload.playerName as string) ?? '玩家', '只剩 1 张，等待喊 UNO')
      ElMessage.warning(`${payload.playerName ?? '玩家'} 只剩 1 张，2 秒内需要喊 UNO！`)
      break
    case 'UNO_CALLED':
      appendAction((payload.playerName as string) ?? '玩家', '喊了 UNO')
      ElMessage.success(`${payload.playerName ?? '玩家'} 喊了 UNO！`)
      break
    case 'UNO_CAUGHT':
      appendAction((payload.catcherName as string) ?? '玩家',
        `抓喊成功，${payload.targetName ?? '玩家'} 罚抽 ${payload.cards ?? 2} 张`)
      ElMessage.warning(`${payload.catcherName ?? '玩家'} 抓喊成功，${payload.targetName ?? '玩家'} 罚抽 ${payload.cards ?? 2} 张`)
      break
    case 'UNO_PENALTY':
      appendAction('system', `${payload.playerName ?? '玩家'} 忘记喊 UNO，罚抽 ${payload.cards ?? 2} 张`)
      ElMessage.warning(`${payload.playerName ?? '玩家'} 忘记喊 UNO，罚抽 ${payload.cards ?? 2} 张`)
      break
    case 'GAME_OVER':
      rankings.value = (payload.rankings ?? []) as UnoRank[]
      appendAction('system', '对局结束')
      break
    case 'ACTION_REJECT': {
      catchPending.value = false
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
  path: '/ws/uno',
  roomId: () => room.value?.roomId,
  playerName: () => myName.value,
  onMessage: handleMessage,
})

const { chatMessages, chatText, addChatMsg, sendChat } = useChat({
  send: (text) => send({ type: 'CHAT', payload: { text } }),
  scrollTarget: chatBox,
})

useRoomEntry({
  gameKey: 'uno',
  loginRedirect: (roomId) => `/uno/${roomId}`,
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
const myTurn = computed(() => currentSeat.value != null && currentSeat.value === mySeat.value)

const STATUS_TEXT: Record<string, string> = {
  WAITING: '等待中',
  PLAYING: '对局中',
  FINISHED: '已结束',
  CLOSED: '已关闭',
}
const statusText = computed(() => STATUS_TEXT[status.value] ?? '—')
const seatedCount = computed(() => room.value?.seats.filter((s) => !!s.name).length ?? 0)
const currentPlayerName = computed(() =>
  snapshot.value?.players.find((p) => p.seatNo === currentSeat.value)?.name ?? '—',
)
const flowDirection = computed(() => snapshot.value?.direction === -1 ? '逆时针 ↺' : '顺时针 ↻')
/** 流程节点之间的连接箭头随出牌方向变化 */
const flowArrow = computed(() => snapshot.value?.direction === -1 ? '←' : '→')

interface UnoFlowPlayer {
  seatNo: number
  name: string
  cardCount: number
  isMe: boolean
  isCurrent: boolean
  afk: boolean
}

/** 页眉下的出牌顺序：按当前方向排列，牌数只在这条流程上展示 */
const flowPlayers = computed<UnoFlowPlayer[]>(() => {
  const players = [...(snapshot.value?.players ?? [])].sort((a, b) => a.seatNo - b.seatNo)
  if (snapshot.value?.direction === -1) players.reverse()
  return players.map((p) => ({
    seatNo: p.seatNo,
    name: p.name,
    cardCount: p.cardCount,
    isMe: p.seatNo === mySeat.value,
    isCurrent: p.seatNo === currentSeat.value,
    afk: p.afk,
  }))
})

/** 仅本人手牌可见：从个性化快照中按 myName 取，绝不使用其他玩家 hand */
const myHand = computed<UnoCard[]>(() => {
  const me = snapshot.value?.players.find((p) => p.seatNo === mySeat.value)
  return me?.hand ?? []
})

const opponents = computed(() =>
  (snapshot.value?.players ?? []).filter((p) => p.seatNo !== mySeat.value),
)

/** 与后端 UnoCard.matches 保持一致：万能任意，其余按有效颜色或同数字/同功能。 */
function cardMatches(card: UnoCard): boolean {
  const top = snapshot.value?.topCard
  if (!top || card.type === 'WILD' || card.type === 'WILD_DRAW4') return true
  const effectiveColor = snapshot.value?.currentColor
  const targetColor = top.type === 'WILD' || top.type === 'WILD_DRAW4' ? effectiveColor : top.color
  if (card.color === targetColor) return true
  if (top.type === 'WILD' || top.type === 'WILD_DRAW4') return false
  if (card.type === 'NUMBER') return top.type === 'NUMBER' && card.number === top.number
  return card.type === top.type
}

const hasPlayableCard = computed(() => myHand.value.some(cardMatches))
const playableCount = computed(() => myHand.value.filter(cardMatches).length)
const canDraw = computed(() => myTurn.value && !hasPlayableCard.value && (snapshot.value?.drawPileSize ?? 0) > 0)

/** 手牌区标记：本人回合且能跟牌才可打出，用于淡绿边框与禁用 */
function canPlayCard(card: UnoCard): boolean {
  return myTurn.value && cardMatches(card)
}

const playableHint = computed(() => {
  if (!myTurn.value) return '等待回合'
  if (playableCount.value) return `${playableCount.value} 张能跟`
  return '没牌能跟，去摸牌'
})

const sortedMyHand = computed<UnoCard[]>(() => {
  const hand = [...myHand.value]
  if (sortMode.value === 'color') {
    hand.sort((a, b) => COLOR_ORDER[a.color] - COLOR_ORDER[b.color]
      || TYPE_ORDER[a.type] - TYPE_ORDER[b.type] || a.number - b.number)
  } else if (sortMode.value === 'type') {
    hand.sort((a, b) => TYPE_ORDER[a.type] - TYPE_ORDER[b.type]
      || COLOR_ORDER[a.color] - COLOR_ORDER[b.color] || a.number - b.number)
  }
  return hand
})

const unoWindow = computed(() => snapshot.value?.pendingUno ?? null)
const unoRemainingMs = computed(() => {
  const window = unoWindow.value
  return window ? Math.max(0, window.deadlineMs - nowMs.value) : 0
})
const canSelfCallUno = computed(() => unoWindow.value?.seatNo === mySeat.value && unoRemainingMs.value > 0)
const unoWindowExpired = computed(() => unoWindow.value != null && unoRemainingMs.value <= 0)
const canCatchUno = computed(() => unoWindow.value != null && unoWindow.value.seatNo !== mySeat.value && unoWindowExpired.value)
/** 出牌堆右侧「喇叭 + 方框」按钮下方的状态说明 */
const unoHint = computed(() => {
  const window = unoWindow.value
  if (!window) return '出到剩 1 张时开启'
  if (window.seatNo === mySeat.value) {
    return unoRemainingMs.value > 0 ? '只剩 1 张，快喊！' : '已超时，等待被抓…'
  }
  return unoWindowExpired.value ? '点抓喊，自动罚 TA 2 张' : '等 TA 喊 UNO'
})

onMounted(() => {
  clockTimer = setInterval(() => { nowMs.value = Date.now() }, 100)
})
onBeforeUnmount(() => {
  if (clockTimer) clearInterval(clockTimer)
})

function playCard(card: UnoCard): void {
  if (!canPlayCard(card)) return
  // 万能牌必须先染色：前端先弹选择，确认后再发一次带 chosenColor 的出牌
  if (card.type === 'WILD' || card.type === 'WILD_DRAW4') {
    pendingWild.value = card
    chosenColor.value = null
    return
  }
  send({ type: 'PLAY_CARD', payload: { cardId: card.cardId } })
}

function confirmWild(): void {
  if (!pendingWild.value || !chosenColor.value) return
  send({
    type: 'PLAY_CARD',
    payload: { cardId: pendingWild.value.cardId, chosenColor: chosenColor.value },
  })
  pendingWild.value = null
}

function draw(): void {
  if (!myTurn.value) return
  send({ type: 'DRAW', payload: {} })
}

function callUno(): void {
  send({ type: 'CALL_UNO', payload: {} })
}

/** 抓喊只发一条 CATCH_UNO：由服务端定位忘喊者并自动罚 2 张，前端不指定目标 */
function catchUno(): void {
  if (!canCatchUno.value || catchPending.value) return
  if (!send({ type: 'CATCH_UNO', payload: {} })) return
  catchPending.value = true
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

/** 房主解散：公共 WS 层校验房主后广播 ROOM_CLOSED，所有玩家回大厅 */
async function dissolveRoom(): Promise<void> {
  try {
    await ElMessageBox.confirm('解散后所有玩家将返回大厅，对局不会保存。确定解散吗？', '解散房间', {
      type: 'warning',
      confirmButtonText: '解散',
      cancelButtonText: '取消',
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
</script>

<template>
  <div class="uno-page">
    <!-- 页眉：与宝石商人/德国心脏病等在线游戏同构的三段式（左=房间号/复制，中=连接/状态/规则，右=返回/大厅/解散） -->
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
        <el-button size="small" plain @click="router.push('/rules/uno')">📖 规则</el-button>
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

    <main v-if="room" class="main">
      <!-- 玩家流程：页眉下单独一行，牌数只在这条流程上展示 -->
      <div v-if="status !== 'WAITING' && flowPlayers.length" class="player-flow">
        <span class="flow-title">出牌顺序</span>
        <ol class="flow-steps">
          <template v-for="(p, i) in flowPlayers" :key="p.seatNo">
            <li class="flow-step" :class="{ current: p.isCurrent, mine: p.isMe }">
              <span class="flow-no">{{ i + 1 }}</span>
              <span class="flow-name">
                {{ p.name }}<small v-if="p.isMe">（我）</small><small v-else-if="p.afk">（待机）</small>
              </span>
              <span class="flow-cards">{{ p.cardCount }} 张</span>
            </li>
            <li v-if="i < flowPlayers.length - 1" class="flow-arrow" aria-hidden="true">{{ flowArrow }}</li>
          </template>
        </ol>
        <span class="flow-now">{{ flowDirection }} · 当前：{{ currentPlayerName }}</span>
      </div>

      <section v-if="status === 'WAITING'" class="waiting">
        <div class="waiting-head">
          <h2>UNO · 等待开局</h2>
          <p class="hint">2-6 人 · 匹配颜色或数字出牌 · 出完前记得喊 UNO</p>
        </div>
        <div class="seat-grid">
          <button
            v-for="seat in room.seats"
            :key="seat.seatNo"
            type="button"
            class="seat-card"
            :class="{ occupied: !!seat.name, mine: seat.name === myName, free: !seat.name }"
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
          </button>
        </div>
        <div class="waiting-ops">
          <button v-if="isHost" class="primary" type="button" :disabled="seatedCount < 2" @click="startGame">
            开始对局（至少 2 人）
          </button>
          <p v-else class="hint">等待房主 {{ room.hostName }} 开局</p>
        </div>
      </section>

      <section v-else class="playing">
        <div class="table">
          <!-- 对手只留名字与回合高亮；牌数在出牌顺序栏展示，不再摆牌背 -->
          <div class="opponents-row">
            <span
              v-for="p in opponents"
              :key="p.seatNo"
              class="opponent"
              :class="{ active: currentSeat === p.seatNo }"
            >
              {{ p.name }}<span v-if="p.afk">（待机）</span>
            </span>
          </div>

          <!-- 三栏：左=摸牌堆，中=出牌堆（严格居中），右=喊 UNO -->
          <div class="center">
            <div class="draw-pile">
              <span class="pile-label">摸牌堆</span>
              <button type="button" class="pile-btn" :disabled="!canDraw" @click="draw">
                <span class="pile-count">{{ snapshot?.drawPileSize ?? 0 }}</span>
              </button>
              <span class="pile-hint">
                {{ !myTurn ? '等待回合' : hasPlayableCard ? '有牌能跟，不能摸牌' : '没牌能跟，摸一张' }}
              </span>
            </div>

            <div class="discard-pile">
              <span class="pile-label">出牌堆</span>
              <div class="top-card" :style="{ '--card': colorHex(snapshot?.topCard?.color) }">
                <span class="card-num">{{ snapshot?.topCard ? typeLabel(snapshot.topCard) : '—' }}</span>
                <span class="card-color">{{ COLOR_META[snapshot?.topCard?.color ?? 'WILD']?.name ?? '' }}</span>
              </div>
              <div class="current-color" :style="{ background: colorHex(snapshot?.currentColor) }">
                当前颜色：{{ COLOR_META[snapshot?.currentColor ?? 'WILD']?.name ?? '—' }}
              </div>
            </div>

            <div class="uno-zone">
              <span class="pile-label">{{ canCatchUno ? '喊 UNO / 抓喊' : '喊 UNO' }}</span>
              <div class="uno-buttons">
                <button class="uno-call" type="button" :disabled="!canSelfCallUno" @click="callUno">
                  <svg class="horn" viewBox="0 0 32 32" fill="none" aria-hidden="true">
                    <path d="M4 12h5l7-5v18l-7-5H4z" fill="currentColor" />
                    <path d="M20 11c2 1.5 3 3 3 5s-1 3.5-3 5M23 8c3 2.5 4.5 5 4.5 8s-1.5 5.5-4.5 8" stroke="currentColor" stroke-width="2" stroke-linecap="round" />
                  </svg>
                  <span class="uno-box">UNO</span>
                  <small class="uno-timer">{{ canSelfCallUno ? `${(unoRemainingMs / 1000).toFixed(1)}s` : '待机' }}</small>
                </button>
                <!-- 仅当别人 2 秒没喊时出现；点一下由服务端自动定位目标并罚 2 张 -->
                <button v-if="canCatchUno" class="uno-catch" type="button" :disabled="catchPending" @click="catchUno">
                  <span class="catch-horn">📢</span>
                  <span class="catch-text">抓喊！</span>
                  <small>{{ catchPending ? '罚牌中…' : '自动罚 2 张' }}</small>
                </button>
              </div>
              <span class="pile-hint">{{ unoHint }}</span>
            </div>
          </div>
        </div>

        <div class="my-area">
          <div class="my-head">
            <strong>我的手牌</strong>
            <span v-if="myTurn" class="turn-on">轮到你了</span>
            <span v-else class="turn-off">{{ currentPlayerName }} 行动中</span>
            <span v-if="snapshot" class="playable-hint" :class="{ none: playableCount === 0 }">{{ playableHint }}</span>
            <div class="sort-controls">
              <button type="button" :class="{ active: sortMode === 'default' }" @click="sortMode = 'default'">原始</button>
              <button type="button" :class="{ active: sortMode === 'color' }" @click="sortMode = 'color'">按颜色</button>
              <button type="button" :class="{ active: sortMode === 'type' }" @click="sortMode = 'type'">按功能</button>
            </div>
          </div>
          <div class="hand">
            <button
              v-for="card in sortedMyHand"
              :key="card.cardId"
              type="button"
              class="card"
              :class="{
                'wild-card': card.type === 'WILD' || card.type === 'WILD_DRAW4',
                playable: canPlayCard(card),
                blocked: myTurn && !cardMatches(card),
              }"
              :style="{ '--card': colorHex(card.color) }"
              :disabled="!canPlayCard(card)"
              @click="playCard(card)"
            >
              <span class="card-top">{{ typeLabel(card) }}</span>
              <span class="card-mid">{{ cardGlyph(card) }}</span>
              <span class="card-bottom">{{ card.type === 'NUMBER' ? card.number : typeLabel(card) }}</span>
            </button>
            <span v-if="!myHand.length" class="hint">等待发牌…</span>
          </div>
        </div>

        <div v-if="pendingWild" class="color-picker">
          <p>选择要指定的颜色</p>
          <button
            v-for="color in COLOR_CHOICES"
            :key="color"
            type="button"
            class="color-btn"
            :style="{ background: colorHex(color) }"
            :class="{ chosen: chosenColor === color }"
            @click="chosenColor = color"
          >
            {{ COLOR_META[color].name }}
          </button>
          <button class="primary" type="button" :disabled="!chosenColor" @click="confirmWild">确认</button>
          <button class="ghost" type="button" @click="pendingWild = null">取消</button>
        </div>

        <div v-if="snapshot" class="pile-info">出牌堆共 {{ snapshot.discardPileSize }} 张</div>

        <div class="bottom-panels">
          <section class="panel chat-panel">
            <h2>玩家聊天</h2>
            <div ref="chatBox" class="chat-box">
              <div v-for="(msg, i) in chatMessages" :key="i" class="chat-msg">
                <span class="who" :style="{ color: whoColor(msg.who) }">{{ msg.who === 'system' ? '' : `${msg.who}：` }}</span>
                <span>{{ msg.text }}</span>
              </div>
              <div v-if="!chatMessages.length" class="hint">暂无消息</div>
            </div>
            <div class="chat-input">
              <input v-model="chatText" type="text" placeholder="说点什么…" maxlength="100" @keyup.enter="sendChat" />
              <button type="button" class="chat-send" :disabled="!chatText.trim()" @click="sendChat">发送</button>
            </div>
          </section>

          <section class="panel log-panel">
            <h2>行动日志</h2>
            <ul class="event-list">
              <li v-for="(log, i) in [...actionLogs].reverse()" :key="i">
                <span class="ev-who" :style="{ color: whoColor(log.who) }">{{ log.who === 'system' ? '系统' : log.who }}</span>
                {{ log.text }}
              </li>
              <li v-if="!actionLogs.length" class="hint">暂无播报</li>
            </ul>
          </section>
        </div>

        <section v-if="rankings.length" class="result">
          <h2>对局结束</h2>
          <div v-for="r in rankings" :key="r.seatNo" class="rank-row">
            <strong>第 {{ r.rank }} 名</strong> {{ r.name }} · 手牌分 {{ r.handScore }} · 得分 {{ r.score }}
          </div>
          <button class="primary" type="button" @click="router.replace('/lobby')">返回大厅</button>
        </section>
      </section>
    </main>
  </div>
</template>

<style scoped lang="scss">
@use '../../styles/room' as room;

// 页眉 / 连接点 / 轮次标签 / 顶号提示 / 座位卡 / 待机标记复用公共 mixin
@include room.room-bar;
@include room.round-info;
@include room.conn-dot;
@include room.room-banner;
@include room.room-waiting;
@include room.afk-tag;

.uno-page { min-height: 100vh; padding: 20px 24px 40px; background: var(--bg); color: var(--ink); font-family: var(--font-body); }
.main { max-width: 1400px; margin: 0 auto; }
/* 对局内容维持原来的桌面宽度，只把页眉与流程条放到统一宽度上 */
.playing { max-width: 1100px; margin: 0 auto; }
.hint { color: var(--muted); font-size: 13px; }

/* 页眉下的出牌顺序：牌数只在这条流程上展示 */
.player-flow {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 12px;
  margin: 0 auto 14px;
  padding: 9px 14px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface-4);

  .flow-title { flex: none; padding-right: 12px; border-right: 1px solid var(--line); color: var(--muted); font-size: 12px; letter-spacing: 1px; }
  .flow-steps { display: flex; align-items: center; justify-content: center; flex-wrap: wrap; gap: 8px; margin: 0; padding: 0; list-style: none; }
  .flow-arrow { color: var(--color-primary); font-size: 15px; font-weight: 800; line-height: 1; }
  .flow-step {
    display: inline-flex; align-items: center; gap: 6px;
    padding: 4px 10px; border: 1px solid var(--line); border-radius: 999px;
    font-size: 12px; color: var(--muted);
    .flow-no { width: 18px; height: 18px; border-radius: 50%; background: var(--surface-2); display: grid; place-items: center; font-size: 10px; }
    .flow-name small { font-size: 10px; opacity: .8; }
    .flow-cards { font-weight: 800; color: var(--ink); }
    &.mine:not(.current) { border-color: var(--color-primary); }
    &.current {
      border-color: var(--color-primary); background: var(--color-primary); color: #fff; font-weight: 700;
      .flow-no { background: rgba(255,255,255,.25); color: #fff; }
      .flow-cards, small { color: #fff; }
    }
  }
  .flow-now { font-size: 12px; color: var(--muted); }
}

/* 等待房间：结构与其它在线游戏一致，仅补背景与标记 */
.waiting-head { text-align: center; h2 { font-family: var(--font-display); font-weight: 400; margin: 0 0 6px; } }
.seat-card {
  width: 100%; background: var(--surface-1); color: var(--ink); font: inherit;
  &.mine { cursor: pointer; }
  .host-badge { display: inline-block; margin-left: 4px; padding: 1px 6px; border-radius: 8px; font-size: 10px; color: var(--color-primary); border: 1px solid var(--color-primary); vertical-align: middle; }
  .seat-tip { margin-top: 6px; font-size: 11px; color: var(--muted); }
}
.primary { padding: 10px 22px; border-radius: 999px; border: 1px solid var(--color-primary); background: var(--color-primary); color: #fff; cursor: pointer; &:disabled { opacity: .5; cursor: not-allowed; } }
.ghost { padding: 10px 18px; border-radius: 999px; border: 1px solid var(--line); background: none; color: var(--ink); cursor: pointer; }
.table { display: flex; flex-direction: column; align-items: center; gap: 22px; padding: 24px; background: var(--surface-2); border-radius: var(--radius); }
.opponents-row { display: flex; flex-wrap: wrap; justify-content: center; gap: 8px; min-height: 20px; }
.opponent {
  padding: 4px 10px; border: 1px solid var(--line); border-radius: 999px;
  background: var(--surface-1); color: var(--muted); font-size: 12px;
  &.active { border-color: var(--color-primary); color: var(--color-primary); font-weight: 700; }
}
/* 左右等宽 + 中间 auto：出牌堆一定落在牌桌正中央 */
.center { display: grid; grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr); align-items: start; justify-items: center; gap: 20px; width: 100%; padding: 8px 0; }
.pile-label { display: block; text-align: center; font-size: 12px; color: var(--muted); margin-bottom: 6px; }
.draw-pile, .discard-pile, .uno-zone { text-align: center; }

/* 出牌堆右侧：喊 UNO 常驻，抓喊只在别人 2 秒超时后并列出现 */
.uno-zone { display: flex; flex-direction: column; align-items: center; }
.uno-buttons { display: flex; flex-wrap: wrap; align-items: stretch; justify-content: center; gap: 10px; }
.uno-call, .uno-catch {
  width: 82px; height: 116px; border-radius: 8px; box-sizing: border-box;
  display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 6px;
  cursor: pointer; background: var(--surface-1); color: #e0512b;
  border: 3px solid #e0512b; box-shadow: 0 4px 10px rgba(0,0,0,.15);
  .horn { width: 30px; height: 30px; }
  .uno-box { display: grid; place-items: center; width: 48px; height: 26px; border: 2px solid currentColor; border-radius: 4px; font-size: 14px; font-weight: 900; letter-spacing: 1px; }
  .uno-timer { font-size: 11px; font-weight: 700; }
  small { font-size: 11px; }
}
.uno-call:not(:disabled) { animation: pulse .6s infinite alternate; }
.uno-call:disabled { opacity: .45; filter: grayscale(.6); cursor: not-allowed; }
.uno-catch { border-color: #c0392b; background: #c0392b; color: #fff; font-weight: 800; .catch-horn { font-size: 26px; } .catch-text { font-size: 14px; } &:disabled { opacity: .6; cursor: wait; } }
.draw-pile .pile-btn { width: 82px; height: 116px; border-radius: 8px; border: 3px solid var(--color-primary); background: repeating-linear-gradient(45deg, var(--color-primary) 0 7px, var(--surface-1) 7px 14px); color: var(--ink); cursor: pointer; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 8px; box-shadow: 0 4px 10px rgba(0,0,0,.15); &:disabled { opacity: .45; cursor: not-allowed; filter: grayscale(.5); } }
.pile-count { background: var(--surface-1); border-radius: 999px; padding: 2px 9px; font-size: 18px; font-weight: 800; }
.pile-hint { display: block; margin-top: 6px; font-size: 11px; color: var(--muted); min-height: 16px; }
.top-card { width: 82px; height: 116px; border-radius: 8px; background: var(--card); color: #fff; display: flex; flex-direction: column; align-items: center; justify-content: center; transform: rotate(-6deg); box-shadow: 0 6px 16px rgba(0,0,0,.2); .card-num { font-size: 26px; font-weight: 800; } .card-color { font-size: 11px; opacity: .85; } }
.current-color { display: inline-block; margin-top: 10px; padding: 6px 12px; border-radius: 999px; color: #fff; font-size: 12px; }
.my-area { margin-top: 24px; }
.my-head { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin-bottom: 10px; font-size: 13px; }
.turn-on { color: var(--color-primary); font-weight: 700; }
.turn-off { color: var(--muted); }
.playable-hint { padding: 2px 10px; border-radius: 999px; border: 1px solid var(--color-primary); color: var(--color-primary); font-size: 12px; font-weight: 700; &.none { border-color: var(--line); color: var(--muted); } }
.sort-controls { margin-left: auto; display: inline-flex; border: 1px solid var(--line); border-radius: 999px; overflow: hidden; button { padding: 4px 10px; border: none; background: var(--surface-1); color: var(--muted); cursor: pointer; font-size: 12px; &.active { background: var(--color-primary); color: #fff; } } }
@keyframes pulse { from { transform: scale(1); } to { transform: scale(1.06); } }
.hand { display: flex; flex-wrap: wrap; gap: 8px; }
.card {
  width: 78px; height: 110px; border-radius: 8px;
  border: 2px solid rgba(0,0,0,.1); background: var(--card); color: #fff;
  display: flex; flex-direction: column; justify-content: space-between; padding: 8px;
  cursor: pointer; transition: transform .15s, box-shadow .15s, opacity .15s;
  .card-top, .card-bottom { font-size: 12px; font-weight: 700; }
  .card-mid { align-self: center; font-size: 30px; font-weight: 800; transform: rotate(-20deg); }
  &.wild-card { background: linear-gradient(135deg, #d94f45 0 25%, #e0a928 25% 50%, #3f9e5c 50% 75%, #3d7fd6 75%); }
  /* 本人回合：能跟的牌只用一圈淡绿边框提示，不加文字角标；其它牌置灰禁用 */
  &.playable { border-color: rgba(63, 158, 92, .75); box-shadow: 0 0 0 2px rgba(63, 158, 92, .14); }
  &.playable:hover { transform: translateY(-4px); }
  &.blocked { opacity: .42; filter: grayscale(.65); }
  &:disabled { cursor: not-allowed; }
  &:disabled:not(.blocked) { opacity: .65; }
}
.color-picker { margin-top: 20px; padding: 16px; border: 1px solid var(--line); border-radius: var(--radius); background: var(--surface-1); display: flex; align-items: center; gap: 10px; flex-wrap: wrap; p { margin: 0 8px 0 0; font-size: 13px; } }
.color-btn { width: 44px; height: 44px; border-radius: 50%; border: 2px solid transparent; color: #fff; cursor: pointer; &.chosen { border-color: var(--ink); } }
.pile-info { margin-top: 14px; font-size: 12px; color: var(--muted); }
/* 聊天与行动日志放在牌桌下方，随内容自然伸展，由页面统一滚动 */
.bottom-panels { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; margin-top: 20px; @media (max-width: 820px) { grid-template-columns: 1fr; } }
.panel { padding: 14px; border: 1px solid var(--line); border-radius: var(--radius); background: var(--surface-1);
  h2 { margin: 0 0 8px; font-size: 13px; color: var(--muted); }
}
.chat-box { min-height: 80px; padding: 8px 10px; margin-bottom: 8px; border: 1px solid var(--line); border-radius: 8px; background: var(--surface-2); }
.chat-msg { margin-bottom: 6px; font-size: 12px; word-break: break-all; }
.who { margin-right: 4px; font-weight: 600; }
.chat-input { display: flex; gap: 8px;
  input { flex: 1; min-width: 0; padding: 6px 10px; border: 1px solid var(--line); border-radius: 6px; background: var(--surface-2); color: var(--ink); font: inherit; font-size: 12px; }
}
.chat-send { padding: 6px 10px; border: 1px solid var(--color-primary); border-radius: 6px; background: var(--color-primary); color: #fff; font-size: 12px; cursor: pointer; &:disabled { opacity: .5; cursor: not-allowed; } }
.event-list { margin: 0; padding: 0; list-style: none;
  li { padding: 3px 0; font-size: 12px; color: var(--muted); line-height: 1.6; }
}
.ev-who { margin-right: 4px; font-weight: 600; }
.result { margin-top: 24px; padding: 20px; border: 1px solid var(--line); border-radius: var(--radius); background: var(--surface-1); }
.rank-row { display: flex; justify-content: space-between; gap: 8px; padding: 4px 0; font-size: 13px; }
</style>
