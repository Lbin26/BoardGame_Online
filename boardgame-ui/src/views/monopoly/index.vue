<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import * as api from '@/api/monopoly'
import type { MpRank, MpRoom, MpSnapshot } from '@/api/monopoly'
import { COLOR_GROUPS, MP_TILES, PLAYER_COLORS, tileGridPos, type MpColorGroup } from './board'
import { useChat, type ChatMessage } from '@/composables/useChat'
import { useGameWebSocket } from '@/composables/useGameWebSocket'
import { forgetLastRoom } from '@/composables/useLastRoom'
import { useRoomEntry } from '@/composables/useRoomEntry'
import { copyText } from '@/utils/clipboard'
import { goBackOrLobby } from '@/utils/navigation'

const router = useRouter()

const room = ref<MpRoom | null>(null)
const snapshot = ref<MpSnapshot | null>(null)
const rankings = ref<MpRank[]>([])
const resultDialog = ref(false)
const resultShown = ref(false)
const myName = ref('')
const actionLogs = ref<ChatMessage[]>([])
const chatBox = ref<HTMLElement | null>(null)

function appendAction(who: string, text: string): void {
  if (!text) return
  actionLogs.value.push({ who, text, whoClass: '' })
  if (actionLogs.value.length > 40) actionLogs.value.shift()
}

function adoptRoom(next: MpRoom | null | undefined): void {
  if (!next) return
  room.value = {
    ...next,
    mySeatNo: next.mySeatNo
      ?? next.seats.find((s) => s.name === myName.value)?.seatNo
      ?? room.value?.mySeatNo
      ?? null,
  }
}

function handleMessage(msg: { type?: string; playerName?: string; payload?: Record<string, any> }): void {
  const payload = msg?.payload ?? {}
  switch (msg?.type) {
    case 'PLAYER_JOINED':
    case 'SEAT_CHANGED':
      adoptRoom(payload.room as MpRoom | null)
      if (payload.snapshot) snapshot.value = payload.snapshot as MpSnapshot
      break
    case 'GAME_START':
      adoptRoom(payload.room as MpRoom | null)
      rankings.value = []
      resultShown.value = false
      resultDialog.value = false
      actionLogs.value = []
      appendAction('system', '对局开始，全员各持 1500 现金')
      break
    case 'STATE_SYNC': {
      snapshot.value = payload as unknown as MpSnapshot
      if (snapshot.value?.status === 'FINISHED' && snapshot.value.rankings?.length && !rankings.value.length) {
        rankings.value = snapshot.value.rankings
      }
      break
    }
    case 'ACTION_EVENT': {
      const lines = Array.isArray(payload.lines) ? (payload.lines as string[]) : []
      for (const line of lines) appendAction('system', line)
      break
    }
    case 'GAME_OVER':
      rankings.value = (payload.rankings ?? []) as MpRank[]
      appendAction('system', '对局结束')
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
  path: '/ws/mp',
  roomId: () => room.value?.roomId,
  playerName: () => myName.value,
  onMessage: handleMessage,
})

const { chatMessages, chatText, addChatMsg, sendChat } = useChat({
  send: (text) => send({ type: 'CHAT', payload: { text } }),
  scrollTarget: chatBox,
})

useRoomEntry({
  gameKey: 'monopoly',
  loginRedirect: (roomId) => `/monopoly/${roomId}`,
  fetchRoom: api.getRoom,
  isValid: (data) => !!data.room,
  applyRoom: (data) => adoptRoom(data.room),
  playerName: myName,
  connect,
})

// ---- 计算属性 ----
const status = computed(() => room.value?.status ?? 'WAITING')
const mySeat = computed(() => room.value?.mySeatNo ?? null)
const isHost = computed(() => !!room.value && room.value.hostName === myName.value)
const phase = computed(() => snapshot.value?.phase ?? 'WAITING')
const currentSeat = computed(() => snapshot.value?.currentSeatNo ?? null)
const myTurn = computed(() => currentSeat.value != null && currentSeat.value === mySeat.value)
const pendingBuyTile = computed(() => {
  const idx = snapshot.value?.pendingBuyIndex
  return idx != null && idx >= 0 ? MP_TILES[idx] : null
})
const myPlayer = computed(() => snapshot.value?.players.find((p) => p.name === myName.value) ?? null)
const myCash = computed(() => myPlayer.value?.cash ?? 0)
const myInJail = computed(() => myPlayer.value?.inJail ?? false)
const myGetOutCards = computed(() => myPlayer.value?.getOutCards ?? 0)
const round = computed(() => snapshot.value?.round ?? 0)
const finished = computed(() => status.value === 'FINISHED' || phase.value === 'FINISHED')

function seatColor(seatNo: number): string {
  return PLAYER_COLORS[(seatNo - 1) % PLAYER_COLORS.length]
}
function ownerSeatOf(tileIndex: number): number | undefined {
  return snapshot.value?.ownership[String(tileIndex)]
}
function housesFor(tileIndex: number): number {
  return myPlayer.value?.houses[String(tileIndex)] ?? 0
}
function houseGlyph(h: number): string {
  if (h <= 0) return ''
  return h === 5 ? '🏨' : '🏠'.repeat(h)
}
function playersOn(tileIndex: number) {
  return (snapshot.value?.players ?? []).filter((p) => p.alive && p.position === tileIndex)
}
function playerNameOfSeat(seatNo: number): string {
  return snapshot.value?.players.find((p) => p.seatNo === seatNo)?.name ?? room.value?.seats.find((s) => s.seatNo === seatNo)?.name ?? `座位${seatNo}`
}
function tileOwnerName(tileIndex: number): string | null {
  const ownerSeat = ownerSeatOf(tileIndex)
  return ownerSeat ? playerNameOfSeat(ownerSeat) : null
}

// ---- 动作 ----
function doRoll() { send({ type: 'ROLL', payload: {} }) }
function doBuy() { send({ type: 'BUY', payload: {} }) }
function doPass() { send({ type: 'PASS', payload: {} }) }
function doEndTurn() { send({ type: 'END_TURN', payload: {} }) }
function doUseCard() { send({ type: 'USE_GET_OUT_CARD', payload: {} }) }
function doPayFine() { send({ type: 'PAY_JAIL_FINE', payload: {} }) }

function doBuild(tileIndex: number) {
  send({ type: 'BUILD', payload: { tileIndex } })
}
function buildableTiles() {
  if (!myPlayer.value) return []
  const me = myPlayer.value
  // 前端只展示"我拥有且能建"的地产：需集齐同色（以是否拥有整组近似，权威校验在后端）
  const owned = Object.keys(snapshot.value?.ownership ?? {})
    .filter((k) => snapshot.value?.ownership[k] === me.seatNo)
    .map((k) => Number(k))
  return owned
    .filter((idx) => MP_TILES[idx]?.type === 'PROPERTY')
    .filter((idx) => (me.houses[String(idx)] ?? 0) < 5)
    .map((idx) => MP_TILES[idx])
}

function startGame() { send({ type: 'START_GAME', payload: {} }) }

async function takeSeat(seatNo: number) {
  if (!room.value) return
  const me = room.value.seats.find((s) => s.name === myName.value)
  if (me?.seatNo === seatNo) {
    const ok = await api.standUp(room.value.roomId, myName.value)
    if (ok.success) adoptRoom(ok.room)
    return
  }
  const res = await api.takeSeat(room.value.roomId, myName.value, seatNo)
  if (res.success) adoptRoom(res.room)
  else ElMessage.warning(res.error ?? '入座失败')
}

async function copyRoomId() {
  if (!room.value) return
  const ok = await copyText(room.value.roomId)
  ElMessage[ok ? 'success' : 'warning'](ok ? '房间号已复制' : '复制失败，请手动复制')
}

function dissolveRoom() {
  ElMessageBox.confirm('确定解散房间吗？', '提示', { type: 'warning' })
    .then(() => send({ type: 'DISSOLVE_ROOM', payload: {} }))
    .catch(() => {})
}

onMounted(() => { /* 进房引导由 useRoomEntry 在 onMounted 完成 */ })

// 按座位排序的玩家列表
const playersSorted = computed(() => [...(snapshot.value?.players ?? [])].sort((a, b) => a.seatNo - b.seatNo))

// ---- 页眉统一：与 UNO/宝石商人同构的状态文案 ----
const STATUS_TEXT: Record<string, string> = {
  WAITING: '等待开局',
  PLAYING: '对局中',
  FINISHED: '已结束',
}
const statusText = computed(() => STATUS_TEXT[status.value] ?? status.value ?? '—')

function backToLobby(): void {
  router.push('/lobby')
}

// ---- 我方资产：按色组汇总地产收集情况 ----
interface GroupProgress {
  group: MpColorGroup
  owned: number[]
  total: number
  houses: number
  complete: boolean
}

const ownership = computed(() => snapshot.value?.ownership ?? {})
const groupProgress = computed<GroupProgress[]>(() => {
  const mineSeat = mySeat.value
  if (mineSeat == null) return []
  const own = ownership.value
  const myHouses = myPlayer.value?.houses ?? {}
  return COLOR_GROUPS.map((group) => {
    const owned = group.tiles.filter((idx) => own[String(idx)] === mineSeat)
    const houses = owned.reduce((sum, idx) => sum + (myHouses[String(idx)] ?? 0), 0)
    return { group, owned, total: group.tiles.length, houses, complete: owned.length === group.tiles.length }
  })
})
const ownedTileCount = computed(() => groupProgress.value.reduce((sum, g) => sum + g.owned.length, 0))
const totalHouseCount = computed(() => groupProgress.value.reduce((sum, g) => sum + g.houses, 0))

// 点击左侧色组 → 棋盘上该组格子间歇高亮，再点取消
const highlightedGroup = ref<string | null>(null)
function toggleHighlight(key: string) {
  highlightedGroup.value = highlightedGroup.value === key ? null : key
}
function isTileHighlighted(index: number): boolean {
  if (!highlightedGroup.value) return false
  return COLOR_GROUPS.find((g) => g.key === highlightedGroup.value)?.tiles.includes(index) ?? false
}
</script>

<template>
  <div class="mp-page">
    <!-- 页眉：与宝石商人/UNO 同构的三段式（左=房间号/复制，中=连接/状态/规则，右=返回/大厅/解散） -->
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
        <el-button size="small" plain @click="router.push('/rules/monopoly')">📖 规则</el-button>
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

    <!-- 骰子栏：页眉下方独立横条，掷骰信息与当前回合一目了然 -->
    <section v-if="status !== 'WAITING'" class="dice-bar">
      <span class="round-tag">第 {{ round }} 轮</span>
      <div class="dice-faces">
        <div class="dice-face">{{ snapshot?.lastD1 ?? '?' }}</div>
        <div class="dice-face">{{ snapshot?.lastD2 ?? '?' }}</div>
        <span v-if="snapshot?.lastD1 != null" class="dice-sum">= {{ (snapshot?.lastD1 ?? 0) + (snapshot?.lastD2 ?? 0) }}</span>
      </div>
      <span class="turn-name" v-if="currentSeat">
        当前：<b :style="{ color: seatColor(currentSeat) }">{{ playerNameOfSeat(currentSeat) }}</b>
      </span>
      <span class="phase-tag">{{ phase }}</span>
    </section>

    <!-- 等待区 -->
    <section v-if="status === 'WAITING'" class="waiting">
      <div class="waiting-head">
        <h2>大富翁 · 等待开局</h2>
        <p>房主点击开始对局，2-8 人均可游玩</p>
      </div>
      <div class="seat-grid">
        <button
          v-for="seat in room?.seats ?? []"
          :key="seat.seatNo"
          class="seat-card"
          :class="{ mine: seat.name === myName, taken: !!seat.name }"
          @click="takeSeat(seat.seatNo)"
        >
          <span class="seat-no">{{ seat.seatNo }} 号位</span>
          <template v-if="seat.name">
            <span class="seat-player">{{ seat.name }}</span>
            <span v-if="seat.name === room?.hostName" class="host-badge">房主</span>
            <span class="seat-tip" :class="{ afk: seat.afk }">
              {{ seat.afk ? '💤 待机' : (seat.online ? '● 在线' : '○ 离线') }}
            </span>
            <span v-if="seat.name === myName" class="seat-tip">点击起身</span>
          </template>
          <template v-else>
            <span class="seat-empty">＋ 点击入座</span>
          </template>
        </button>
      </div>
      <div class="waiting-ops">
        <el-button v-if="isHost" type="primary" :disabled="(room?.seats.filter((s) => !!s.name).length ?? 0) < 2" @click="startGame">
          开始对局（至少 2 人）
        </el-button>
        <span v-else class="waiting-tip">等待房主 {{ room?.hostName }} 开局…</span>
      </div>
    </section>

    <!-- 对局区：左=我方资产 / 中=棋盘 / 右=战报+聊天 -->
    <main v-else class="playing">
      <!-- 左：玩家 + 我方资产（街区收集情况） -->
      <aside class="asset-col">
        <div class="players-panel">
          <h4>👥 玩家</h4>
          <div
            v-for="p in playersSorted"
            :key="p.seatNo"
            class="player-row"
            :class="{ me: p.name === myName, out: !p.alive, active: p.seatNo === currentSeat }"
          >
            <i class="p-dot" :style="{ background: seatColor(p.seatNo) }"></i>
            <span class="p-name">{{ p.name }}</span>
            <span class="p-cash">¥{{ p.cash }}</span>
            <span v-if="!p.alive" class="p-out">出局</span>
            <span v-else-if="p.inJail" class="p-jail">⛓</span>
          </div>
        </div>

        <div v-if="myPlayer" class="my-assets">
          <h4>💼 我的资产</h4>
          <div class="asset-summary">
            <span class="cash">现金 <b>¥{{ myCash }}</b></span>
            <span class="worth">总资产 <b>¥{{ myPlayer.netWorth }}</b></span>
            <span class="stat">地产 <b>{{ ownedTileCount }}</b> · 建筑 <b>{{ totalHouseCount }}</b></span>
          </div>
          <div class="asset-flags">
            <span v-if="myInJail" class="in-jail">⛓ 监狱中（{{ myPlayer.jailTurns }}/3）</span>
            <span v-if="myGetOutCards" class="get-out">🎫 免狱卡 ×{{ myGetOutCards }}</span>
          </div>
        </div>

        <div class="collection-panel">
          <h4>🏘 街区收集 <small>已集齐即可建房</small></h4>
          <div class="collection-list">
            <div
              v-for="g in groupProgress"
              :key="g.group.key"
              class="collection-row"
              :class="{ complete: g.complete, 'none-owned': g.owned.length === 0, active: highlightedGroup === g.group.key }"
              @click="toggleHighlight(g.group.key)"
              :title="'点击高亮「' + g.group.name + '」色组格子'"
            >
              <i class="group-swatch" :style="{ background: g.group.color }"></i>
              <span class="group-name">{{ g.group.name }}</span>
              <span class="group-tiles">
                <i
                  v-for="idx in g.group.tiles"
                  :key="idx"
                  class="mini-tile"
                  :class="{ owned: g.owned.includes(idx) }"
                  :title="MP_TILES[idx].name"
                  :style="g.owned.includes(idx) ? { background: seatColor(mySeat!) } : undefined"
                ></i>
              </span>
              <span class="group-count">{{ g.owned.length }}/{{ g.total }}</span>
              <span v-if="g.houses" class="group-house">🏠{{ g.houses }}</span>
              <span v-else-if="g.complete" class="group-ready">可建</span>
            </div>
          </div>
        </div>
      </aside>

      <!-- 中：棋盘（口字环绕，40 格沿外圈一圈，中间留给游戏信息） -->
      <section class="board-col">
        <!-- 操作区：棋盘上方 -->
        <div class="action-zone">
          <template v-if="finished">
            <el-button type="primary" @click="resultDialog = true">查看结算</el-button>
          </template>
          <!-- 蹲狱且轮到掷骰阶段：可掷双数/用卡/付保释金出狱 -->
          <template v-else-if="myTurn && myInJail && phase === 'ROLL'">
            <p class="hint">你在监狱中，掷出双数即可出狱</p>
            <div class="btn-row">
              <el-button type="primary" @click="doRoll">🎲 掷骰出狱</el-button>
              <el-button v-if="myGetOutCards > 0" @click="doUseCard">🎫 用免狱卡</el-button>
              <el-button @click="doPayFine">💰 付 50 出狱</el-button>
            </div>
          </template>
          <!-- 刚落"入狱"格的当回合：后端已置 BUILD，此时只能结束回合，否则按钮都会因阶段不符被拒 -->
          <template v-else-if="myTurn && myInJail && phase === 'BUILD'">
            <p class="hint">你被送进监狱，下轮掷双数或用卡出狱</p>
            <el-button type="primary" size="large" @click="doEndTurn">结束回合 ➡</el-button>
          </template>
          <template v-else-if="myTurn && phase === 'ROLL'">
            <el-button type="primary" size="large" @click="doRoll">🎲 掷骰移动</el-button>
          </template>
          <template v-else-if="myTurn && phase === 'BUY_DECISION' && pendingBuyTile">
            <p class="hint">{{ pendingBuyTile.name }} 无主，是否出价 ¥{{ pendingBuyTile.price }} 购买？</p>
            <div class="btn-row">
              <el-button type="primary" @click="doBuy">✅ 购买 ¥{{ pendingBuyTile.price }}</el-button>
              <el-button @click="doPass">❌ 放弃</el-button>
            </div>
          </template>
          <template v-else-if="myTurn && phase === 'BUILD'">
            <div class="build-list" v-if="buildableTiles().length">
              <p class="hint">可建设街区（点击建房/升级）：</p>
              <el-button
                v-for="t in buildableTiles()"
                :key="t.index"
                size="small"
                plain
                @click="doBuild(t.index)"
              >🏠 {{ t.name }} ({{ housesFor(t.index) }}/5)</el-button>
            </div>
            <el-button type="primary" size="large" @click="doEndTurn">结束回合 ➡</el-button>
          </template>
          <template v-else>
            <p class="hint">等待 {{ currentSeat ? playerNameOfSeat(currentSeat) : '…' }} 行动</p>
          </template>
        </div>

        <div class="board-wrap">
          <div class="board-grid">
            <div
              v-for="tile in MP_TILES"
              :key="tile.index"
              class="tile"
              :class="[
                't-' + tile.type.toLowerCase(),
                {
                  'has-bar': tile.type === 'PROPERTY',
                  'tile-buyable': pendingBuyTile?.index === tile.index && myTurn && phase === 'BUY_DECISION',
                  'tile-owned': !!ownerSeatOf(tile.index),
                  'tile-highlight': isTileHighlighted(tile.index),
                },
              ]"
              :style="{
                gridRow: tileGridPos(tile.index).row + 1,
                gridColumn: tileGridPos(tile.index).col + 1,
                '--tile-color': tile.color ?? '#ccc',
                '--owner-color': ownerSeatOf(tile.index) ? seatColor(ownerSeatOf(tile.index)!) : 'transparent',
              }"
            >
              <span class="tile-no">{{ tile.index }}</span>
              <span class="tile-name">{{ tile.name }}</span>
              <span v-if="tile.price" class="tile-price">¥{{ tile.price }}</span>
              <span v-if="tileOwnerName(tile.index)" class="tile-owner">
                ●{{ tileOwnerName(tile.index) }}
              </span>
              <span v-if="housesFor(tile.index)" class="tile-house">{{ houseGlyph(housesFor(tile.index)) }}</span>
              <span class="pawns">
                <i
                  v-for="p in playersOn(tile.index)"
                  :key="p.seatNo"
                  class="pawn"
                  :style="{ background: seatColor(p.seatNo) }"
                  :title="p.name"
                >{{ p.seatNo }}</i>
              </span>
            </div>

            <!-- 棋盘中心信息区 -->
            <div class="board-center">
              <div class="center-logo">🎯 大富翁</div>
              <div class="center-round">第 {{ round }} 轮 · {{ phase }}</div>
              <div class="center-turn" v-if="currentSeat">
                当前行动：<b :style="{ color: seatColor(currentSeat) }">{{ playerNameOfSeat(currentSeat) }}</b>
              </div>
              <div class="center-dice">
                <span class="center-die">{{ snapshot?.lastD1 ?? '?' }}</span>
                <span class="center-die">{{ snapshot?.lastD2 ?? '?' }}</span>
                <span v-if="snapshot?.lastD1 != null" class="center-sum">= {{ (snapshot?.lastD1 ?? 0) + (snapshot?.lastD2 ?? 0) }}</span>
              </div>
              <div class="center-msg">{{ snapshot?.lastMessage || '掷骰开始你的回合' }}</div>
            </div>
          </div>
        </div>
      </section>

      <!-- 右：聊天 + 战报 -->
      <aside class="side-col">
        <div class="chat-panel">
          <h4>💬 聊天</h4>
          <ul ref="chatBox" class="chat-list">
            <li v-for="(m, i) in chatMessages" :key="i"><b>{{ m.who }}</b>：{{ m.text }}</li>
          </ul>
          <el-input v-model="chatText" size="small" placeholder="说点什么…" @keyup.enter="sendChat" />
        </div>
        <div class="feed-box">
          <h4>📢 战报</h4>
          <ul class="feed-list">
            <li v-for="(l, i) in actionLogs" :key="i">{{ l.text }}</li>
          </ul>
        </div>
      </aside>
    </main>

    <!-- 结算弹窗 -->
    <el-dialog v-model="resultDialog" title="🎉 对局结算" width="420px" align-center>
      <div v-if="rankings.length" class="result-list">
        <div v-for="(r, i) in rankings" :key="r.seatNo" class="result-row" :class="{ champion: i === 0, me: r.name === myName }">
          <span class="r-medal">{{ i === 0 ? '👑' : `${i + 1}` }}</span>
          <span class="r-name">{{ r.name }}</span>
          <span class="r-score">¥{{ r.score }}</span>
        </div>
      </div>
      <template #footer>
        <el-button @click="resultDialog = false">关闭</el-button>
        <el-button type="primary" @click="router.push('/lobby')">返回大厅</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
@use '../../styles/room' as room;

@include room.room-bar;
@include room.round-info;
@include room.conn-dot;
@include room.room-banner;

/* —— 全部使用 DiceGo 主题变量：dark/light 切换自动跟随 —— */
.mp-page { min-height: 100vh; background: transparent; color: var(--ink); padding: 20px 24px 40px; }
.bar-center .round-info { white-space: nowrap; }
.link { background: none; border: none; color: var(--color-primary); cursor: pointer; font: inherit; }

/* 骰子栏：页眉下方独立横条 */
.dice-bar {
  display: flex; align-items: center; justify-content: center; gap: 22px;
  max-width: 1500px; margin: 0 auto 14px; padding: 12px 18px;
  background: var(--surface-1); border: 1px solid var(--line); border-radius: var(--radius); box-shadow: var(--shadow-1); flex-wrap: wrap;
}
.dice-faces { display: flex; align-items: center; gap: 12px; }
.dice-face { width: 48px; height: 48px; border-radius: 10px; background: var(--surface-2); border: 1px solid var(--line); box-shadow: var(--shadow-1); display: flex; align-items: center; justify-content: center; font-size: 24px; font-weight: 700; color: var(--ink); }
.dice-sum { font-size: 18px; font-weight: 700; color: var(--color-primary); }
.round-tag { background: var(--color-primary); color: #fff; border-radius: 12px; padding: 3px 12px; font-size: 12px; }
.turn-name { font-size: 14px; }
.phase-tag { color: var(--muted); font-size: 12px; padding: 2px 10px; border: 1px solid var(--line); border-radius: 999px; }

.waiting { max-width: 880px; margin: 40px auto; text-align: center; }
.waiting-head h2 { margin: 0 0 6px; }
.waiting-head p { color: var(--muted); margin: 0 0 24px; }
.seat-grid { display: flex; flex-wrap: wrap; justify-content: center; gap: 14px; margin-bottom: 24px; }
.seat-card { flex: 0 0 150px; min-height: 110px; border: 2px solid var(--line); border-radius: var(--radius); background: var(--surface-1); color: var(--ink); padding: 12px; cursor: pointer; display: flex; flex-direction: column; align-items: center; gap: 6px; position: relative; transition: border-color .15s; }
.seat-card:hover { border-color: var(--color-primary); }
.seat-card.taken { border-color: var(--accent-line); }
.seat-card.mine { border-color: var(--color-primary); box-shadow: 0 0 0 2px var(--accent-soft); }
.seat-no { font-size: 12px; color: var(--muted); }
.seat-player { font-weight: 600; font-size: 15px; }
.host-badge { font-size: 10px; color: #fff; background: var(--color-primary); border-radius: 8px; padding: 1px 8px; }
.seat-tip { font-size: 11px; color: var(--ok); }
.seat-tip.afk { color: var(--muted); }
.seat-empty { color: var(--muted); font-size: 13px; margin: auto 0; }
.waiting-ops { margin-top: 8px; }
.waiting-tip { color: var(--muted); font-size: 14px; }

/* 三栏：左右固定 260px，中间棋盘吸收剩余宽度并居中 */
.playing { display: grid; grid-template-columns: 260px minmax(0, 1fr) 260px; gap: 16px; padding: 16px; max-width: 1560px; margin: 0 auto; align-items: start; }
.asset-col, .board-col, .side-col { background: var(--surface-1); border: 1px solid var(--line); border-radius: var(--radius); padding: 14px; box-shadow: var(--shadow-1); color: var(--ink); }
.asset-col, .side-col { display: flex; flex-direction: column; }

/* 左栏：玩家 / 资产 / 街区收集 */
.feed-box h4, .players-panel h4, .chat-panel h4, .my-assets h4, .collection-panel h4 { margin: 0 0 8px; font-size: 13px; }
.collection-panel h4 small { font-weight: 400; color: var(--muted); font-size: 11px; margin-left: 4px; }
.my-assets { margin-top: 16px; padding-top: 12px; border-top: 1px solid var(--line); }
.asset-summary { display: flex; flex-direction: column; gap: 4px; font-size: 12px; }
.asset-summary b { color: var(--ok); font-size: 14px; }
.asset-summary .stat b { color: var(--color-primary); }
.asset-flags { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 6px; font-size: 12px; }
.in-jail { color: var(--danger); }
.get-out { color: var(--advance); }

.collection-panel { margin-top: 16px; padding-top: 12px; border-top: 1px solid var(--line); }
.collection-list { display: flex; flex-direction: column; gap: 5px; }
.collection-row { display: flex; align-items: center; gap: 6px; font-size: 11px; padding: 3px 4px; border-radius: 6px; cursor: pointer; user-select: none; transition: background .15s, box-shadow .15s; }
.collection-row:hover { background: var(--surface-3); }
.collection-row.complete { background: var(--ok-soft); }
.collection-row.none-owned { opacity: .55; }
.collection-row.active { box-shadow: inset 3px 0 var(--color-primary); background: var(--accent-soft); opacity: 1; }
.group-swatch { width: 8px; height: 14px; border-radius: 2px; flex: none; }
.group-name { width: 34px; flex: none; color: var(--ink); }
.group-tiles { display: flex; gap: 2px; flex: 1; }
.mini-tile { width: 9px; height: 9px; border-radius: 2px; border: 1px solid var(--line); background: var(--surface-2); }
.mini-tile.owned { border-color: transparent; }
.group-count { color: var(--muted); width: 26px; text-align: right; }
.group-house { color: var(--advance); }
.group-ready { color: var(--ok); font-weight: 700; }

/* 中栏：口字环绕棋盘（11×11，外圈 40 格，中间 9×9 信息区） */
.board-wrap { width: 100%; max-width: 760px; margin: 0 auto; }
.board-grid { display: grid; grid-template-columns: repeat(11, 1fr); grid-template-rows: repeat(11, 1fr); gap: 2px; aspect-ratio: 1 / 1; width: 100%; }
.tile { position: relative; border: 1px solid var(--line); border-radius: 4px; background: var(--surface-2); padding: 2px; display: flex; flex-direction: column; justify-content: center; align-items: center; font-size: 9px; overflow: hidden; min-width: 0; min-height: 0; }
.tile-no { position: absolute; top: 1px; left: 3px; font-size: 8px; color: var(--muted); line-height: 1; z-index: 2; }
/* 色组色条放格子底部，不再压住顶部格号 */
.tile.has-bar::after { content: ''; position: absolute; bottom: 0; left: 0; right: 0; height: 4px; background: var(--tile-color); }
.tile-name { text-align: center; line-height: 1.1; word-break: break-all; margin-top: 4px; max-width: 100%; }
.tile-price { color: var(--muted); font-size: 8px; }
.tile-owner { font-size: 8px; font-weight: 700; max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: #fff; text-shadow: 0 1px 2px rgba(0,0,0,.55); }
.tile-house { font-size: 9px; }
/* 功能格：用主题变量打底，保证深浅主题均可读 */
.t-go, .t-jail, .t-freeparking, .t-gotojail { font-weight: 700; background: var(--surface-3); }
.t-chance { background: var(--accent-soft); }
.t-community { background: var(--ok-soft); }
.t-tax { background: var(--surface-3); }
.t-railroad, .t-utility { background: var(--surface-3); }
/* 已购地产：整格背景换成拥有者玩家色（游戏语义色，不随主题） */
.tile-owned { background: var(--owner-color) !important; }
.tile-owned .tile-name, .tile-owned .tile-price, .tile-owned .tile-no { color: #fff; text-shadow: 0 1px 2px rgba(0,0,0,.55); }
.tile-buyable { outline: 3px solid var(--ok); animation: blink 1s infinite; }
@keyframes blink { 50% { outline-color: var(--accent-line); } }
/* 色组高亮：间歇闪烁描边，让对应格子一眼可见 */
.tile-highlight { outline: 2px solid var(--color-primary); outline-offset: -2px; z-index: 3; animation: groupPulse 1.1s ease-in-out infinite; }
.tile-highlight .tile-no { color: var(--color-primary); font-weight: 700; }
@keyframes groupPulse { 0%, 100% { outline-color: var(--color-primary); } 50% { outline-color: transparent; } }
.pawns { display: flex; flex-wrap: wrap; gap: 1px; justify-content: center; margin-top: 2px; }
.pawn { width: 12px; height: 12px; border: 1px solid #fff; border-radius: 50%; color: #fff; font-size: 8px; display: inline-flex; align-items: center; justify-content: center; font-style: normal; box-shadow: 0 1px 2px rgba(0,0,0,.4); }

/* 棋盘中心信息区 */
.board-center {
  grid-row: 2 / 11; grid-column: 2 / 11;
  display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 12px;
  background: var(--surface-3); border: 1px solid var(--line); border-radius: 8px;
  text-align: center; padding: 16px; overflow: hidden;
}
.center-logo { font-size: clamp(18px, 2.4vw, 30px); font-weight: 800; color: var(--color-primary); letter-spacing: 2px; }
.center-round { font-size: 13px; color: var(--muted); }
.center-turn { font-size: 14px; color: var(--ink); }
.center-dice { display: flex; align-items: center; gap: 10px; }
.center-die { width: 42px; height: 42px; border-radius: 8px; background: var(--surface-1); border: 1px solid var(--line); box-shadow: var(--shadow-1); display: grid; place-items: center; font-size: 22px; font-weight: 800; color: var(--ink); }
.center-sum { font-size: 16px; font-weight: 700; color: var(--color-primary); }
.center-msg { font-size: 12px; color: var(--muted); max-width: 90%; line-height: 1.5; }

.action-zone { text-align: center; padding: 0 0 14px; min-height: 56px; }
.hint { color: var(--muted); font-size: 13px; margin: 6px 0 12px; }
.btn-row { display: flex; flex-wrap: wrap; gap: 8px; justify-content: center; }
.build-list { display: flex; flex-wrap: wrap; gap: 6px; justify-content: center; margin-bottom: 10px; }
.build-list .hint { width: 100%; }

/* 右栏：聊天（上）+ 战报（下） */
.chat-panel { margin-top: 0; }
.feed-box { border-top: 1px solid var(--line); padding-top: 12px; margin-top: 14px; }
.feed-list { list-style: none; padding: 0; margin: 0; max-height: 260px; overflow-y: auto; font-size: 12px; }
.feed-list li { padding: 3px 0; border-bottom: 1px dashed var(--line); color: var(--muted); }

.player-row { display: flex; align-items: center; gap: 6px; padding: 6px 4px; font-size: 12px; border-radius: 6px; }
.player-row.me { background: var(--accent-soft); }
.player-row.out { opacity: .45; text-decoration: line-through; }
.player-row.active { box-shadow: inset 3px 0 var(--color-primary); }
.p-dot { width: 10px; height: 10px; border-radius: 50%; flex: none; }
.p-name { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.p-cash { color: var(--ok); font-weight: 600; }
.p-out, .p-jail { color: var(--danger); font-size: 11px; }
.chat-list { list-style: none; padding: 0; margin: 0 0 8px; max-height: 220px; overflow-y: auto; font-size: 12px; }
.chat-list li { padding: 2px 0; }
/* 自然细滚动条：深浅主题自适应，不再用浏览器默认粗滚动条 */
.feed-list, .chat-list { scrollbar-width: thin; scrollbar-color: var(--line) transparent; }
.feed-list::-webkit-scrollbar, .chat-list::-webkit-scrollbar { width: 6px; }
.feed-list::-webkit-scrollbar-track, .chat-list::-webkit-scrollbar-track { background: transparent; }
.feed-list::-webkit-scrollbar-thumb, .chat-list::-webkit-scrollbar-thumb { background: var(--line); border-radius: 6px; }
.feed-list::-webkit-scrollbar-thumb:hover, .chat-list::-webkit-scrollbar-thumb:hover { background: var(--muted); }

.result-list { display: flex; flex-direction: column; gap: 8px; }
.result-row { display: flex; align-items: center; gap: 12px; padding: 8px 12px; border-radius: 8px; background: var(--surface-2); }
.result-row.champion { background: var(--accent-soft); box-shadow: inset 3px 0 0 #f5c542; }
.result-row.me { background: var(--accent-soft); box-shadow: inset 3px 0 0 var(--color-primary); }
.result-row.champion.me { box-shadow: inset 3px 0 0 #f5c542, inset 6px 0 0 var(--color-primary); }
.r-medal { font-size: 18px; }
.r-name { flex: 1; font-weight: 600; }
.r-score { color: var(--ok); }

@media (max-width: 1200px) {
  .playing { grid-template-columns: 220px minmax(0, 1fr); }
  .side-col { grid-column: 1 / -1; }
}
@media (max-width: 760px) {
  .playing { grid-template-columns: 1fr; }
}
</style>
