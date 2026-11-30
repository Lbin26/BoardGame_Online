<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import * as api from '@/api/root'
import type {
  RootActionPayload,
  RootCard,
  RootFactionCode,
  RootPiece,
  RootRanking,
  RootRoomInfo,
  RootSnapshot,
  RootSnapshotPlayer,
} from '@/api/root'
import { useGameWebSocket } from '@/composables/useGameWebSocket'
import { useRoomEntry } from '@/composables/useRoomEntry'
import { useChat } from '@/composables/useChat'
import { copyText } from '@/utils/clipboard'
import { resolveMySeat } from '@/utils/halliSeat'
import { goBackOrLobby } from '@/utils/navigation'
import {
  CARDS,
  CLEARINGS,
  DAY_PHASES,
  MAP_VIEW_H,
  MAP_VIEW_W,
  PANEL_SLOTS,
  PATH_LINKS,
  SUIT_META,
  mapX,
  nodePiecePos,
  nodeRuinPath,
  nodeSlotRect,
  scheduleOf,
  slotUrl,
  type DayPhaseKey,
} from '@/constants/rootBoard'
import { cardTranslation } from '@/constants/rootTranslations'

const router = useRouter()

const room = ref<RootRoomInfo | null>(null)
const snapshot = ref<RootSnapshot | null>(null)
const rankings = ref<RootRanking[]>([])
const myName = ref('')
const chatBox = ref<HTMLElement | null>(null)

const FACTION_META: Record<RootFactionCode, {
  name: string; en: string; color: string; icon: string; piece: string; desc: string; art: string
}> = {
  MARQUISE: { name: '猫侯爵', en: 'Marquise de Cat', color: '#d98c3f', icon: '🐈', piece: '工坊', desc: '建造与采集，工业扩张', art: '/art/root/faction/marquise.webp' },
  EYRIE: { name: '鹰王朝', en: 'Eyrie Dynasties', color: '#3f7fd9', icon: '🦅', piece: '巢穴', desc: '连携行动，声望飞涨', art: '/art/root/faction/eyrie.webp' },
  ALLIANCE: { name: '林地联盟', en: 'Woodland Alliance', color: '#4a9e4a', icon: '🐇', piece: '同情', desc: '煽动叛乱，根基扩张', art: '/art/root/faction/alliance.webp' },
  VAGABOND: { name: '流浪者', en: 'The Vagabond', color: '#c9a227', icon: '🦝', piece: '物品', desc: '探索遗迹，独行得分', art: '/art/root/faction/vagabond.webp' },
}

const PIECE_ICON: Record<string, string> = { WARRIOR: '♟️', BUILDING: '🏠', TOKEN: '🔸', RUIN: '🏛️' }

/** 四位基础派系对应的官方角色面板正面槽位 */
const FACTION_PANEL_SLOT_ID: Record<RootFactionCode, string> = {
  MARQUISE: 'panel.marquise.front',
  EYRIE: 'panel.eyrie.front',
  ALLIANCE: 'panel.alliance.front',
  VAGABOND: 'panel.vagabond-a.front',
}

const { chatMessages, chatText, addChatMsg, sendChat } = useChat({
  send: (text) => send({ type: 'CHAT', payload: { text } }),
  scrollTarget: chatBox,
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
    case 'CHAT':
      addChatMsg(msg.playerName ?? '?', (payload.text as string) ?? '')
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
const currentPlayer = computed(() =>
  snapshot.value?.players.find((p) => p.seatNo === snapshot.value?.currentSeatNo) ?? null,
)
/** 服务端 step 是唯一真相：DAWN→黎明、DAY→白天、DUSK→夜晚 */
const dayPhase = computed<DayPhaseKey>(() => {
  if (snapshot.value?.step === 'DAWN') return 'DAWN'
  if (snapshot.value?.step === 'DUSK') return 'NIGHT'
  return 'DAY'
})
const isConfirmPhase = computed(() => dayPhase.value === 'DAWN' || dayPhase.value === 'NIGHT')
const isMyTurn = computed(() => connected.value && snapshot.value?.phase === 'TURN'
  && dayPhase.value === 'DAY' && currentPlayer.value?.name === myName.value)

const playerBySeat = computed(() => {
  const map = new Map<number, RootSnapshotPlayer>()
  for (const p of snapshot.value?.players ?? []) map.set(p.seatNo, p)
  return map
})

const phaseMeta = computed(() => DAY_PHASES.find((p) => p.key === dayPhase.value)!)
const phaseIndex = computed(() => DAY_PHASES.findIndex((p) => p.key === dayPhase.value))

/** 黎明/夜晚各展示 5 秒倒计时，倒计时结束才允许确认；服务端仍要求全员确认才推进 */
const confirmCountdown = ref(0)
const localConfirmed = ref(false)
let confirmTimer: number | undefined
const phaseKey = computed(() => [
  snapshot.value?.round, snapshot.value?.currentSeatNo, snapshot.value?.step,
].join('-'))
watch(phaseKey, () => {
  localConfirmed.value = false
  if (confirmTimer !== undefined) window.clearInterval(confirmTimer)
  confirmTimer = undefined
  if (!isConfirmPhase.value) {
    confirmCountdown.value = 0
    return
  }
  confirmCountdown.value = 5
  confirmTimer = window.setInterval(() => {
    confirmCountdown.value = Math.max(0, confirmCountdown.value - 1)
    if (confirmCountdown.value === 0 && confirmTimer !== undefined) {
      window.clearInterval(confirmTimer)
      confirmTimer = undefined
    }
  }, 1000)
})
onUnmounted(() => {
  if (confirmTimer !== undefined) window.clearInterval(confirmTimer)
})

const confirmedSeats = computed(() => snapshot.value?.stepConfirms ?? [])
const myConfirmed = computed(() => localConfirmed.value
  || (!!mySeat.value && confirmedSeats.value.includes(mySeat.value)))
const canConfirm = computed(() => isConfirmPhase.value && !!mySeat.value
  && !myConfirmed.value && confirmCountdown.value === 0)

const myFaction = computed(() => (mySeat.value ? playerBySeat.value.get(mySeat.value) : undefined))
const mySchedule = computed(() => scheduleOf(myFaction.value?.factionCode))

/** 我的派系面板：手牌下方单独展示官方正面图 */
const myPanelSlot = computed(() => {
  const code = myFaction.value?.factionCode
  if (!code) return null
  return PANEL_SLOTS.find((s) => s.id === FACTION_PANEL_SLOT_ID[code]) ?? null
})
const myPanelUrl = computed(() => (myPanelSlot.value ? slotUrl(myPanelSlot.value) : ''))

/** 双击手牌查看技能效果；优先用中文翻译表，其次回退到图鉴卡文 */
const activeCard = ref<RootCard | null>(null)
watch(() => snapshot.value?.myHand.map((c) => c.key).join('|'), (keys) => {
  if (activeCard.value && !keys?.split('|').includes(activeCard.value.key)) activeCard.value = null
})
function cardNameOf(card: RootCard): string {
  return cardTranslation(card.imageKey)?.name ?? card.name
}
function cardEffectOf(card: RootCard): string {
  const translated = cardTranslation(card.imageKey)?.text
  if (translated) return translated
  const digest = CARDS.find((c) => c.key === card.imageKey)?.text
  if (digest) return digest
  return card.kind === 'DOMINANCE'
    ? '至少 10 VP 时可在白天激活；黎明达成控制条件即获胜。'
    : '制作后按卡面说明获得分数或物品；本平台简化引擎只结算 VP。'
}
function showCardEffect(card: RootCard): void {
  activeCard.value = card
}

function myPhaseLines(key: DayPhaseKey): string[] {
  return mySchedule.value?.[key.toLowerCase() as 'dawn' | 'day' | 'night'] ?? []
}

/** 棋盘：合并静态坐标与服务端下发的清空地状态 */
const boardCells = computed(() => CLEARINGS.map((c) => {
  const live = snapshot.value?.clearings.find((x) => x.id === c.id)
  return { ...c, live }
}))

const clearingLines = computed(() => PATH_LINKS.map(([a, b]) => {
  const from = CLEARINGS.find((c) => c.id === a)!
  const to = CLEARINGS.find((c) => c.id === b)!
  return { id: `${a}-${b}`, x1: mapX(from.x), y1: from.y, x2: mapX(to.x), y2: to.y }
}))

const selectedClearing = ref<string | null>(null)
const selectedCard = ref<string | null>(null)
const actionMode = ref<'NONE' | 'MOVE' | 'BATTLE' | 'BUILD' | 'PLACE'>('NONE')

const selectedCell = computed(() => boardCells.value.find((c) => c.id === selectedClearing.value) ?? null)

function pieceStyle(piece: RootPiece): Record<string, string> {
  const seat = playerBySeat.value.get(piece.seatNo)
  return { '--pc': seat?.color ?? (piece.seatNo === 0 ? '#6b7280' : '#888') }
}

function selectClearing(cell: (typeof boardCells.value)[number]): void {
  if (!isMyTurn.value) return
  if (actionMode.value === 'MOVE' || actionMode.value === 'BATTLE'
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
  if (mode === 'NONE') selectedClearing.value = null
}

function sendAction(payload: RootActionPayload): void {
  if (!send({ type: 'ACTION', payload })) ElMessage.warning('连接断开，操作未发送')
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

function confirmPhase(): void {
  if (!canConfirm.value) return
  localConfirmed.value = true
  if (!send({ type: 'CONFIRM_PHASE', payload: {} })) {
    localConfirmed.value = false
    ElMessage.warning('连接断开，确认未发送')
  }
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
        <span class="round-info">目标 {{ snapshot?.victoryTarget ?? 30 }} 声望</span>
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
        <h2>选择你的派系</h2>
        <p class="hint">点击派系卡入座。至少 2 名玩家后由房主开始，先积累到 30 声望者获胜。</p>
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
        <div class="waiting-actions">
          <button v-if="isHost" type="button" class="primary" :disabled="seatCount < 2" @click="startGame">
            🌲 开始对局（{{ seatCount }}/2）
          </button>
          <span v-else class="hint">等待房主开始对局…</span>
        </div>
      </section>
      <section class="panel">
        <h2>玩法说明</h2>
        <p class="rule-text">
          除官方完整规则外，本房间采用「自洽精简版」：黎明执行派系自动效果，白天每回合 3 个行动点
          （搜刮 / 制作 / 行军 / 建造 / 布置 / 战斗 / 支配），夜晚按派系结算声望。
          地图上有 13 处清空地与 22 条道路，棋子以 emoji 代替。先到 {{ snapshot?.victoryTarget ?? 30 }} 声望，
          或激活支配卡后达成控制条件即获胜。
        </p>
      </section>
    </div>

    <!-- 对局区：左侧时段 / 个人流程，右侧主操作区 -->
    <div v-else-if="snapshot" class="room-body in-game">
      <aside class="side-rail">
        <section class="rail-card phase-card">
          <span class="rail-eyebrow">当前时段</span>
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

        <section v-if="isConfirmPhase" class="rail-card confirm-card">
          <h3>确认{{ phaseMeta.label }}</h3>
          <p class="rail-eyebrow">
            {{ confirmCountdown > 0 ? `${confirmCountdown} 秒后可确认` : '需所有在场玩家确认' }}
          </p>
          <button type="button" class="confirm-btn" :disabled="!canConfirm" @click="confirmPhase">
            {{ myConfirmed ? '✓ 已确认' : `确认${phaseMeta.label}` }}
          </button>
          <ul class="confirm-list">
            <li
              v-for="p in snapshot.players"
              :key="p.seatNo"
              :class="{ ok: confirmedSeats.includes(p.seatNo) }"
            >
              <span>{{ p.name }}</span>
              <small>{{ confirmedSeats.includes(p.seatNo) ? '已确认' : '待确认' }}</small>
            </li>
          </ul>
        </section>

        <section class="rail-card">
          <h3>我的行动流程</h3>
          <p class="rail-eyebrow">{{ myFaction?.factionName ?? '当前派系' }} · 第 {{ snapshot.round }} 轮</p>
          <ol class="flow-list">
            <li
              v-for="(p, i) in DAY_PHASES"
              :key="p.key"
              :class="{ current: p.key === dayPhase, done: phaseIndex > i }"
            >
              <span class="flow-dot">{{ phaseIndex > i ? '✓' : i + 1 }}</span>
              <div>
                <strong>{{ p.icon }} {{ p.label }}</strong>
                <ul>
                  <li v-for="(line, j) in myPhaseLines(p.key)" :key="j">
                    {{ line }}
                  </li>
                </ul>
              </div>
            </li>
          </ol>
          <p class="rail-note">
            {{ isConfirmPhase ? '黎明/夜晚结算中，全员确认后才能进入下一阶段。'
              : isMyTurn ? '轮到你行动，白天可点选下方行动。'
                : `等待 ${currentPlayer?.name ?? '其他玩家'} 行动…` }}
          </p>
        </section>
      </aside>

      <main class="game-main">
      <section class="panel status-bar">
        <div class="status-main">
          <strong>{{ phaseMeta.label }}</strong>
          <span v-if="mySeat" class="tag">我的座位 {{ mySeat }}</span>
          <span class="tag">当前：{{ currentPlayer?.name ?? '—' }}
            <template v-if="snapshot.phase === 'TURN'">（剩 {{ snapshot.actionsLeft }} 点）</template>
          </span>
          <span v-if="snapshot.dominance" class="tag dom">
            🏁 {{ playerBySeat.get(snapshot.dominance.seatNo)?.name }} 已激活支配卡
          </span>
        </div>
        <p class="hint">
          <template v-if="snapshot.phase === 'FINISHED'">对局结束，查看最终排名。</template>
          <template v-else-if="isMyTurn">轮到你行动：点选下方行动，再点地图上的清空地作为目标。</template>
          <template v-else>等待 {{ currentPlayer?.name ?? '其他玩家' }} 行动…</template>
        </p>
      </section>

      <section class="panel">
        <h2>派系声望</h2>
        <div class="score-grid">
          <div
            v-for="p in snapshot.players"
            :key="p.seatNo"
            class="score-card"
            :class="{ active: p.seatNo === snapshot.currentSeatNo, mine: p.name === myName }"
            :style="{ '--faction': p.color }"
          >
            <div class="sc-head">
              <span class="sc-icon">{{ FACTION_META[p.factionCode]?.icon }}</span>
              <span class="sc-name">{{ p.name }}</span>
              <span v-if="p.name === myName" class="sc-you">你</span>
            </div>
            <div class="sc-faction">{{ p.factionName }}</div>
            <div class="sc-vp"><strong>{{ p.vp }}</strong><small> / {{ snapshot.victoryTarget }} 声望</small></div>
            <div class="vp-track"><i :style="{ width: Math.min(100, p.vp / snapshot.victoryTarget * 100) + '%' }"></i></div>
            <div class="sc-meta">🃏 {{ p.cards }} · ♟️ {{ p.warriors }} · 🏠 {{ p.buildings }} · 🔸 {{ p.tokens }}</div>
            <div class="sc-detail">{{ p.scoreDetail }}</div>
          </div>
        </div>
      </section>

      <!-- 地图棋盘 -->
      <section class="panel">
        <h2>森林版图 <small>（{{ actionMode === 'NONE' ? '点选清空地查看' : '点选清空地作为目标' }}）</small></h2>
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
                targetable: isMyTurn && actionMode !== 'NONE',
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
        </div>
      </section>

      <!-- 行动面板 -->
      <section v-if="snapshot.phase === 'TURN'" class="panel">
        <h2>行动 <small v-if="isMyTurn">（剩 {{ snapshot.actionsLeft }} 点）</small></h2>
        <div v-if="isMyTurn" class="action-row">
          <button type="button" class="act-btn" @click="gather">🌾 搜刮 <small>抽 1 张牌</small></button>
          <button type="button" class="act-btn" @click="craft">⚒️ 制作 <small>弃牌得分</small></button>
          <button type="button" class="act-btn" :class="{ on: actionMode === 'MOVE' }" @click="setMode('MOVE')">🚶 行军 <small>选目标清空地</small></button>
          <button type="button" class="act-btn" :class="{ on: actionMode === 'BUILD' }" @click="setMode('BUILD')">🏗️ 建造 <small>选己方清空地</small></button>
          <button type="button" class="act-btn" :class="{ on: actionMode === 'PLACE' }" @click="setMode('PLACE')">📍 布置 <small>放士兵/同情</small></button>
          <button type="button" class="act-btn" :class="{ on: actionMode === 'BATTLE' }" @click="setMode('BATTLE')">⚔️ 战斗 <small>选敌方清空地</small></button>
          <button type="button" class="act-btn" @click="dominance">🏁 支配 <small>需 ≥10 声望</small></button>
          <div class="battle-group">
            <span>快速攻击：</span>
            <button
              v-for="p in snapshot.players.filter((x) => x.name !== myName)"
              :key="p.seatNo"
              type="button" class="act-btn small" @click="battleBySeat(p.seatNo)"
            >{{ p.name }}</button>
          </div>
          <button type="button" class="act-btn end" @click="endTurn">⏭ 结束回合</button>
        </div>
        <p v-else class="hint">
          {{ isConfirmPhase ? '黎明/夜晚需全员确认，确认后才能开始白天行动。' : '等待当前玩家结束回合…' }}
        </p>
      </section>

      <!-- 手牌：接入卡面素材，双击查看技能效果 -->
      <section v-if="inGame && snapshot.myHand.length" class="panel">
        <h2>我的手牌 <small>（{{ snapshot.myHand.length }} 张 · 牌库 {{ snapshot.deckCount }}）</small></h2>
        <div class="hand-row">
          <button
            v-for="card in snapshot.myHand"
            :key="card.key"
            type="button"
            class="hand-card"
            :class="{ selected: selectedCard === card.key, locked: !card.craftable && card.kind === 'CRAFT' }"
            :style="{ '--suit': SUIT_META[card.suit.toLowerCase()]?.color ?? '#888' }"
            :title="`${cardNameOf(card)} · ${card.kind === 'DOMINANCE' ? '支配卡' : SUIT_META[card.suit.toLowerCase()]?.zh + '花色'} · ${card.vp} 分${card.craftable ? ' · 可制作' : ''} · 双击查看技能`"
            @click="selectedCard = selectedCard === card.key ? null : card.key"
            @dblclick="showCardEffect(card)"
          >
            <img :src="`/art/root/library/card/${card.imageKey}.webp`" :alt="card.name" loading="lazy" />
            <span class="hc-badge">{{ card.kind === 'DOMINANCE' ? '🏁' : SUIT_META[card.suit.toLowerCase()]?.emoji }}</span>
          </button>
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
        <p class="hint">单击选牌后再点「制作」可指定卡牌；双击卡面查看技能效果；置灰卡表示缺少对应花色的制作件。</p>
      </section>

      <!-- 我的派系面板：紧跟手牌下方 -->
      <section v-if="inGame && myPanelSlot" class="panel faction-panel-section">
        <h2>我的派系面板 <small>（{{ myFaction?.factionName ?? '当前派系' }}）</small></h2>
        <img
          class="faction-panel-art"
          :src="myPanelUrl"
          :alt="`${myFaction?.factionName ?? '当前派系'}面板正面`"
          loading="lazy"
        />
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
      <section class="panel">
        <h2>行动播报</h2>
        <ul class="event-list">
          <li v-for="e in [...snapshot.events].reverse().slice(0, 14)" :key="e.seq">
            <span class="ev-code">{{ e.code }}</span> {{ e.message }}
          </li>
          <li v-if="!snapshot.events.length" class="hint">暂无播报</li>
        </ul>
      </section>

      <section class="panel chat-panel">
        <h2>聊天</h2>
        <div ref="chatBox" class="chat-box">
          <div v-for="(m, i) in chatMessages" :key="i" class="chat-msg" :class="m.whoClass">
            <strong>{{ m.who }}：</strong>{{ m.text }}
          </div>
          <div v-if="!chatMessages.length" class="hint">暂无消息</div>
        </div>
        <div class="chat-input">
          <el-input v-model="chatText" placeholder="说点什么…" @keyup.enter="sendChat" />
          <el-button type="primary" @click="sendChat">发送</el-button>
        </div>
      </section>
      </aside>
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
.room-body.in-game {
  display: grid;
  grid-template-columns: 212px minmax(0, 1fr) 280px;
  gap: 12px;
  align-items: start;
  margin-left: -16px;
  @media (max-width: 1200px) {
    grid-template-columns: 212px minmax(0, 1fr);
    .right-rail { grid-column: 1 / -1; position: static; }
  }
  @media (max-width: 760px) {
    grid-template-columns: 1fr;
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
.right-rail {
  position: sticky; top: 12px;
  .chat-box { height: 220px; }
}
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
.flow-list {
  list-style: none; margin: 10px 0 0; padding: 0;
  > li { display: grid; grid-template-columns: 20px 1fr; gap: 8px; padding: 8px 0; border-top: 1px dashed var(--line, #e5e7eb); }
  strong { font-size: 12px; }
  ul { margin: 4px 0 0; padding-left: 14px; li { font-size: 11px; line-height: 1.6; color: var(--muted, #6b7280); } }
  > li.current { background: rgba(47, 125, 79, 0.08); border-radius: 8px; }
  > li.done .flow-dot { background: #2f7d4f; color: #fff; }
}
.flow-dot {
  display: grid; place-items: center; width: 18px; height: 18px;
  border: 1px solid var(--line, #e5e7eb); border-radius: 50%; font-size: 10px;
}
.rail-note { margin: 10px 0 0; font-size: 11px; color: var(--muted, #6b7280); line-height: 1.6; }
.confirm-card { border-left-color: #e6a23c; }
.confirm-btn {
  width: 100%; margin-top: 8px; padding: 8px 0;
  border: none; border-radius: 8px; background: #2f7d4f; color: #fff;
  font-size: 13px; font-weight: 700; cursor: pointer;
  &:disabled { background: var(--bg-soft, #e5e7eb); color: var(--muted, #6b7280); cursor: not-allowed; }
}
.confirm-list {
  list-style: none; margin: 10px 0 0; padding: 0;
  li {
    display: flex; justify-content: space-between; gap: 6px;
    padding: 4px 0; font-size: 11px; border-top: 1px dashed var(--line, #e5e7eb);
    small { color: #b45309; }
    &.ok small { color: #2f7d4f; }
  }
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
.host-badge { font-size: 11px; background: #f59e0b; color: #fff; border-radius: 4px; padding: 1px 6px; }
.seat-act { font-size: 11px; border: 1px solid var(--line, #e5e7eb); background: transparent; border-radius: 4px; padding: 1px 8px; cursor: pointer; }
.seat-empty-hint { font-size: 12px; color: var(--muted, #6b7280); }
.waiting-actions { margin-top: 16px; .primary { background: #2f7d4f; color: #fff; border: none; border-radius: 8px; padding: 10px 22px; font-size: 14px; cursor: pointer; &:disabled { opacity: .5; cursor: not-allowed; } } }

.status-bar .status-main { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; font-size: 15px; .tag { font-size: 12px; background: var(--bg-soft, #f3f4f6); border-radius: 999px; padding: 3px 10px; &.dom { background: #fef3c7; color: #92400e; } } }

.score-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 10px; @media (max-width: 760px) { grid-template-columns: repeat(2, 1fr); } }
.score-card {
  border: 2px solid var(--line, #e5e7eb); border-top: 4px solid var(--faction, #888);
  border-radius: 10px; padding: 10px; overflow: hidden;
  &.active { box-shadow: 0 0 0 2px var(--faction, #888); }
  &.mine { background: color-mix(in srgb, var(--faction, #888) 6%, transparent); }
}
.sc-head { display: flex; align-items: center; gap: 6px; }
.sc-icon { font-size: 20px; }
.sc-name { font-weight: 700; font-size: 13px; }
.sc-you { font-size: 10px; color: #fff; background: var(--faction, #888); border-radius: 4px; padding: 1px 5px; }
.sc-faction { font-size: 11px; color: var(--muted, #6b7280); margin: 2px 0 6px; }
.sc-vp strong { font-size: 22px; }
.sc-vp small { font-size: 11px; color: var(--muted, #6b7280); }
.vp-track { height: 6px; background: var(--bg-soft, #f3f4f6); border-radius: 999px; overflow: hidden; margin: 6px 0; i { display: block; height: 100%; background: var(--faction, #888); } }
.sc-meta { font-size: 11px; color: var(--muted, #6b7280); }
.sc-detail { font-size: 10px; color: var(--faction, #888); margin-top: 2px; }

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
.node.targetable:hover .node-circle { fill: #eaf6ee; }
.node-name { font-size: 2.5px; fill: #4a3520; font-weight: 500; pointer-events: none; }
.node-piece { font-size: 2.6px; fill: var(--pc, #222); pointer-events: none; }
.clearing-detail { margin-top: 10px; font-size: 12px; display: flex; gap: 10px; flex-wrap: wrap; color: var(--muted, #6b7280); }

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

.hand-row { display: flex; gap: 8px; flex-wrap: wrap; }
.hand-card {
  position: relative; width: 66px; height: 92px; padding: 0; overflow: hidden;
  border: 2px solid var(--suit, #888); border-radius: 6px; background: #f3f4f6; cursor: pointer;
  img { width: 100%; height: 100%; object-fit: cover; }
  &.selected { box-shadow: 0 0 0 3px #f59e0b; }
  &.locked { filter: grayscale(.7); opacity: .6; }
  .hc-badge { position: absolute; left: 2px; top: 2px; font-size: 12px; background: rgba(255,255,255,.85); border-radius: 4px; padding: 0 3px; }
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
.faction-panel-art {
  display: block; width: 100%; max-width: 760px; margin: 0 auto;
  border-radius: 8px; border: 1px solid var(--line, #e5e7eb);
}

.rank-list { list-style: none; margin: 0; padding: 0; li { display: flex; align-items: center; gap: 10px; padding: 8px 10px; border-bottom: 1px solid var(--line, #e5e7eb); &.winner { background: #fef3c7; font-weight: 700; } } }
.rank-no { width: 24px; text-align: center; color: var(--muted, #6b7280); }
.rank-name { flex: 1; }
.rank-faction { font-size: 12px; color: var(--muted, #6b7280); }
.rank-vp { font-size: 13px; }
.event-list { list-style: none; margin: 0; padding: 0; max-height: 200px; overflow-y: auto; li { font-size: 12px; padding: 4px 0; border-bottom: 1px dashed var(--line, #e5e7eb); } }
.ev-code { font-size: 10px; color: #2f7d4f; background: #eaf6ee; border-radius: 3px; padding: 1px 4px; margin-right: 4px; }
.chat-box { height: 160px; overflow-y: auto; border: 1px solid var(--line, #e5e7eb); border-radius: 8px; padding: 8px; margin-bottom: 8px; }
.chat-msg { font-size: 13px; padding: 2px 0; &.system { color: #b45309; } &.spectator strong { color: #6b7280; } }
.chat-input { display: flex; gap: 8px; }
.loading { text-align: center; padding: 60px 0; color: var(--muted, #6b7280); }
</style>
