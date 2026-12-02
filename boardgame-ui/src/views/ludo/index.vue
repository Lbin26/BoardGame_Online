<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import * as api from '@/api/ludo'
import type { LudoPiece, LudoRank, LudoRoomInfo, LudoSnapshot } from '@/api/ludo'
import { useGameWebSocket } from '@/composables/useGameWebSocket'
import { forgetLastRoom } from '@/composables/useLastRoom'
import { useRoomEntry } from '@/composables/useRoomEntry'
import { copyText } from '@/utils/clipboard'
import { goBackOrLobby } from '@/utils/navigation'

const router = useRouter()

const room = ref<LudoRoomInfo | null>(null)
const snapshot = ref<LudoSnapshot | null>(null)
const rankings = ref<LudoRank[]>([])
const myName = ref('')
const rolling = ref(false)
const lastDice = ref<number | null>(null)

const COLORS: Record<string, { name: string; hex: string; emoji: string }> = {
  red: { name: '红', hex: '#d94f45', emoji: '🔴' },
  yellow: { name: '黄', hex: '#e0a928', emoji: '🟡' },
  blue: { name: '蓝', hex: '#3d7fd6', emoji: '🔵' },
  green: { name: '绿', hex: '#3f9e5c', emoji: '🟢' },
}
const PLAYER_COLORS = ['red', 'yellow', 'blue', 'green']

function colorOf(seatNo: number | null | undefined): string {
  return seatNo == null ? 'red' : PLAYER_COLORS[(seatNo - 1) % 4] ?? 'red'
}

function nameOfSeat(seatNo: number | null | undefined): string {
  if (seatNo == null) return '—'
  return (
    snapshot.value?.pieces.find((p) => p.seatNo === seatNo)?.playerName ??
    room.value?.seats.find((s) => s.seatNo === seatNo)?.name ??
    `座位 ${seatNo}`
  )
}

function adoptRoom(next: LudoRoomInfo | null | undefined): void {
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
  const mine = snapshot.value.pieces.find((p) => p.playerName === myName.value)?.seatNo
  if (mine) room.value = { ...room.value, mySeatNo: mine }
}

function handleMessage(msg: { type?: string; payload?: Record<string, any> }): void {
  const payload = msg?.payload ?? {}
  switch (msg?.type) {
    case 'PLAYER_JOINED':
    case 'SEAT_CHANGED':
      adoptRoom(payload.room as LudoRoomInfo | null)
      if (payload.snapshot) snapshot.value = payload.snapshot as LudoSnapshot
      break
    case 'GAME_START':
      adoptRoom(payload.room as LudoRoomInfo | null)
      rankings.value = []
      lastDice.value = null
      rolling.value = false
      break
    case 'STATE_SYNC':
      snapshot.value = payload as unknown as LudoSnapshot
      syncMySeat()
      break
    case 'DICE_RESULT':
      lastDice.value = typeof payload.dice === 'number' ? payload.dice : null
      rolling.value = false
      break
    case 'MOVE_RESULT':
    case 'PIECE_CAPTURED':
      if (snapshot.value?.lastEvent) {
        // 事件文本由快照下发，这里不重复组装，避免口径漂移
      }
      break
    case 'GAME_OVER':
      rankings.value = (payload.rankings ?? []) as LudoRank[]
      break
    case 'ACTION_REJECT':
      rolling.value = false
      ElMessage.warning((payload.message as string) ?? '操作被拒绝')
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
  path: '/ws/ludo',
  roomId: () => room.value?.roomId,
  playerName: () => myName.value,
  onMessage: handleMessage,
})

useRoomEntry({
  gameKey: 'ludo',
  loginRedirect: (roomId) => `/ludo/${roomId}`,
  fetchRoom: api.getRoom,
  isValid: (data) => !!data.room,
  applyRoom: (data) => adoptRoom(data.room),
  playerName: myName,
  connect,
})

const status = computed(() => room.value?.status ?? 'WAITING')
const mySeat = computed(() => room.value?.mySeatNo ?? null)
const isHost = computed(() => !!room.value && room.value.hostName === myName.value)
const phase = computed(() => snapshot.value?.phase ?? 'AWAIT_ROLL')
const currentSeat = computed(() => snapshot.value?.currentSeatNo ?? null)
const myTurn = computed(() => currentSeat.value != null && currentSeat.value === mySeat.value)

const STATUS_TEXT: Record<string, string> = {
  WAITING: '等待中',
  PLAYING: '对局中',
  FINISHED: '已结束',
  CLOSED: '已关闭',
}
const statusText = computed(() => STATUS_TEXT[status.value] ?? '—')
const phaseText = computed(() => {
  if (phase.value === 'AWAIT_ROLL') return '等待掷骰'
  if (phase.value === 'AWAIT_MOVE') return '选择棋子'
  return '已结束'
})
const seatedCount = computed(() => room.value?.seats.filter((s) => !!s.name).length ?? 0)

interface LudoFlowPlayer {
  seatNo: number
  name: string
  colorName: string
  hex: string
  finishedCount: number
  isMe: boolean
  isCurrent: boolean
}

/** 页眉下的行动顺序：按座位顺时针排列，终点进度只在这条流程上展示 */
const flowPlayers = computed<LudoFlowPlayer[]>(() =>
  (room.value?.seats ?? [])
    .filter((s) => !!s.name)
    .map((s) => {
      const meta = COLORS[colorOf(s.seatNo)]
      return {
        seatNo: s.seatNo,
        name: s.name ?? '',
        colorName: meta?.name ?? '',
        hex: meta?.hex ?? '#999',
        finishedCount: snapshot.value?.rankings.find((r) => r.seatNo === s.seatNo)?.finishedCount ?? 0,
        isMe: s.seatNo === mySeat.value,
        isCurrent: s.seatNo === currentSeat.value,
      }
    }),
)

const myPieces = computed(() =>
  snapshot.value?.pieces.filter((p) => p.seatNo === mySeat.value) ?? [],
)

/** 跑道 52 格按「当前座位视角」重排，让自己起点始终在上方，读盘更直观 */
const trackCells = computed(() => {
  const offset = (mySeat.value ?? 1) * 13
  return Array.from({ length: 52 }, (_, i) => (i + offset) % 52)
})

function pieceAt(absPos: number): LudoPiece[] {
  return snapshot.value?.pieces.filter((p) => p.state === 'ON_TRACK' && p.trackPos === absPos) ?? []
}

function piecesAtBase(): LudoPiece[] {
  return myPieces.value.filter((p) => p.state === 'AT_BASE')
}

function roll(): void {
  if (!myTurn.value || phase.value !== 'AWAIT_ROLL' || rolling.value) return
  rolling.value = true
  send({ type: 'ROLL', payload: {} })
}

function move(piece: LudoPiece): void {
  if (!myTurn.value || phase.value !== 'AWAIT_MOVE') return
  send({ type: 'SELECT_PIECE', payload: { pieceId: piece.pieceId } })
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
  <div class="ludo-page">
    <!-- 页眉：与宝石商人/德国心脏病等在线游戏同构的三段式（左=房间号/复制，中=连接/状态/阶段/规则，右=返回/大厅/解散） -->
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
        <span class="round-info">{{ phaseText }}</span>
        <el-button size="small" plain @click="router.push('/rules/ludo')">📖 规则</el-button>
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
      <!-- 玩家流程：页眉下单独一行，终点进度只在这条流程上展示 -->
      <div v-if="status !== 'WAITING' && flowPlayers.length" class="player-flow">
        <span class="flow-title">行动顺序</span>
        <ol class="flow-steps">
          <template v-for="(p, i) in flowPlayers" :key="p.seatNo">
            <li class="flow-step" :class="{ current: p.isCurrent, mine: p.isMe }">
              <span class="flow-dot" :style="{ background: p.hex }"></span>
              <span class="flow-no">{{ i + 1 }}</span>
              <span class="flow-name">{{ p.colorName }} · {{ p.name }}<small v-if="p.isMe">（我）</small></span>
              <span class="flow-cards">{{ p.finishedCount }}/4</span>
            </li>
            <li v-if="i < flowPlayers.length - 1" class="flow-arrow" aria-hidden="true">→</li>
          </template>
        </ol>
        <span class="flow-now">当前：{{ nameOfSeat(currentSeat) }}</span>
      </div>

      <!-- 等待层 -->
      <section v-if="status === 'WAITING'" class="waiting">
        <div class="waiting-head">
          <h2>飞行棋 · 等待开局</h2>
          <p class="hint">2-4 人 · 掷出 6 起飞 · 撞子送回机场</p>
        </div>
        <div class="seat-grid">
          <button
            v-for="seat in room.seats"
            :key="seat.seatNo"
            type="button"
            class="seat-card"
            :class="{ occupied: !!seat.name, mine: seat.name === myName, free: !seat.name }"
            :style="{ '--seat': COLORS[colorOf(seat.seatNo)].hex }"
            @click="seat.name === myName ? standUp() : takeSeat(seat.seatNo)"
          >
            <div class="seat-no">{{ seat.seatNo }} 号位</div>
            <template v-if="seat.name">
              <div class="seat-player">
                <span class="seat-dot"></span>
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
              <div class="seat-player"><span class="seat-dot"></span>空位</div>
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

      <!-- 对局层 -->
      <section v-else class="playing">

        <div class="board-wrap">
          <div class="board">
            <div
              v-for="pos in trackCells"
              :key="pos"
              class="cell"
              :class="{ 'safe-cell': [0, 13, 26, 39].includes(pos) }"
              :style="{ '--seat': COLORS[colorOf(Math.floor(pos / 13) + 1)].hex }"
            >
              <span class="pos">{{ pos }}</span>
              <span
                v-for="piece in pieceAt(pos)"
                :key="piece.playerName + piece.pieceId"
                class="piece"
                :style="{ background: COLORS[piece.color]?.hex ?? '#999' }"
                :title="`${piece.playerName} 的 ${piece.pieceId + 1} 号棋子`"
              />
            </div>
          </div>

          <aside class="panel">
            <div class="dice-box">
              <div class="dice">{{ lastDice ?? snapshot?.dice ?? '—' }}</div>
              <button
                v-if="myTurn && phase === 'AWAIT_ROLL'"
                class="primary"
                type="button"
                :disabled="rolling"
                @click="roll"
              >
                {{ rolling ? '掷骰中…' : '掷骰子' }}
              </button>
              <p v-else-if="myTurn" class="hint">选择一枚棋子移动</p>
              <p v-else class="hint">等待 {{ nameOfSeat(currentSeat) }} 行动</p>
            </div>

            <div class="my-pieces">
              <h3>我的棋子</h3>
              <button
                v-for="piece in myPieces"
                :key="piece.pieceId"
                type="button"
                class="piece-chip"
                :class="{
                  movable: myTurn && phase === 'AWAIT_MOVE' && piece.state === 'ON_TRACK',
                  finished: piece.state === 'FINISHED',
                }"
                :disabled="!(myTurn && phase === 'AWAIT_MOVE' && piece.state === 'ON_TRACK')"
                @click="move(piece)"
              >
                {{ piece.pieceId + 1 }} · {{ piece.state === 'AT_BASE' ? '机场' : piece.state === 'FINISHED' ? '终点' : `第 ${(piece.progress ?? 0) + 1} 格` }}
              </button>
              <p v-if="piecesAtBase().length && phase === 'AWAIT_MOVE'" class="hint">掷出 6 才能从机场起飞（选机场棋子）</p>
            </div>

            <div v-if="snapshot?.lastEvent" class="event">{{ snapshot.lastEvent }}</div>
          </aside>
        </div>

        <section v-if="rankings.length" class="result">
          <h2>对局结束</h2>
          <div v-for="r in rankings" :key="r.seatNo" class="rank-row">
            <strong>第 {{ r.rank }} 名</strong> {{ r.playerName }}（{{ r.finishedCount }}/4）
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

.ludo-page { min-height: 100vh; padding: 20px 24px 40px; background: var(--bg); color: var(--ink); font-family: var(--font-body); }
.main { max-width: 1400px; margin: 0 auto; }
/* 对局内容维持原来的桌面宽度，只把页眉与流程条放到统一宽度上 */
.playing { max-width: 1100px; margin: 0 auto; }
.hint { color: var(--muted); font-size: 13px; }

/* 页眉下的行动顺序：终点进度只在这条流程上展示 */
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
    .flow-dot { width: 9px; height: 9px; border-radius: 50%; flex: none; }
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
  &.mine { border-color: var(--seat); cursor: pointer; }
  .seat-dot { display: inline-block; width: 10px; height: 10px; margin-right: 4px; border-radius: 50%; background: var(--seat); vertical-align: middle; }
  .host-badge { display: inline-block; margin-left: 4px; padding: 1px 6px; border-radius: 8px; font-size: 10px; color: var(--color-primary); border: 1px solid var(--color-primary); vertical-align: middle; }
  .seat-tip { margin-top: 6px; font-size: 11px; color: var(--muted); }
}
.primary { padding: 10px 22px; border-radius: 999px; border: 1px solid var(--color-primary); background: var(--color-primary); color: #fff; cursor: pointer; &:disabled { opacity: .5; cursor: not-allowed; } }
.board-wrap { display: grid; grid-template-columns: minmax(0, 1fr) 280px; gap: 20px; @media (max-width: 820px) { grid-template-columns: 1fr; } }
.board { display: grid; grid-template-columns: repeat(13, 1fr); gap: 3px; padding: 12px; background: var(--surface-2); border-radius: var(--radius); aspect-ratio: 1; }
.cell { position: relative; border-radius: 4px; background: var(--surface-1); border: 1px solid var(--line); display: flex; align-items: center; justify-content: center; &.safe-cell { background: color-mix(in srgb, var(--seat) 18%, var(--surface-1)); } .pos { position: absolute; top: 1px; left: 2px; font-size: 8px; color: var(--muted); } .piece { width: 42%; height: 42%; border-radius: 50%; border: 1px solid rgba(0,0,0,.2); } }
.panel { background: var(--surface-1); border: 1px solid var(--line); border-radius: var(--radius); padding: 16px; }
.dice-box { text-align: center; .dice { width: 72px; height: 72px; margin: 0 auto 12px; display: grid; place-items: center; font-size: 32px; font-weight: 700; border: 1px solid var(--line); border-radius: 12px; background: var(--surface-2); } }
.my-pieces, .event { margin-top: 18px; h3 { font-size: 13px; margin: 0 0 8px; color: var(--muted); } }
.piece-chip { display: block; width: 100%; margin: 4px 0; padding: 7px 10px; text-align: left; border: 1px solid var(--line); border-radius: 6px; background: var(--surface-2); color: var(--ink); font-size: 12px; cursor: default; &.movable { cursor: pointer; border-color: var(--color-primary); } &.finished { opacity: .6; } }
.event { font-size: 12px; color: var(--muted); line-height: 1.6; }
.rank-row { display: flex; justify-content: space-between; gap: 8px; padding: 4px 0; font-size: 12px; }
.result { margin-top: 24px; padding: 20px; border: 1px solid var(--line); border-radius: var(--radius); background: var(--surface-1); }
</style>
