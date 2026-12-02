/**
 * 飞行棋标准十字棋盘坐标（15×15，row/col 从 0 开始）。
 *
 * 坐标与后端 LudoBoard 的绝对跑道格一一对应：
 * - 跑道 pos 0-51 顺时针绕十字走一圈，起点格 0/13/26/39 分别是红/黄/蓝/绿的安全格；
 * - 座位 1-4 的机场在四个角，终点航道从各自起点旁的入口通往中心；
 * - homePos 0-4 在航道格上，5（完成）落在中心格。
 *
 * 前端只负责表达布局，棋子 progress/trackPos/homePos 仍以后端快照为准。
 */

export type BoardCoord = readonly [row: number, col: number]

export const LUDO_BOARD_SIZE = 15

/** 跑道 52 格，索引即后端 trackPos */
export const LUDO_TRACK: readonly BoardCoord[] = [
  [6, 1], [6, 2], [6, 3], [6, 4], [6, 5],
  [5, 6], [4, 6], [3, 6], [2, 6], [1, 6], [0, 6], [0, 7], [0, 8],
  [1, 8], [2, 8], [3, 8], [4, 8], [5, 8],
  [6, 9], [6, 10], [6, 11], [6, 12], [6, 13], [6, 14], [7, 14], [8, 14],
  [8, 13], [8, 12], [8, 11], [8, 10], [8, 9],
  [9, 8], [10, 8], [11, 8], [12, 8], [13, 8], [14, 8], [14, 7], [14, 6],
  [13, 6], [12, 6], [11, 6], [10, 6], [9, 6],
  [8, 5], [8, 4], [8, 3], [8, 2], [8, 1], [8, 0], [7, 0], [6, 0],
]

/** 与后端 LudoBoard.SAFE_CELLS 一致 */
export const LUDO_SAFE_CELLS: readonly number[] = [0, 13, 26, 39]

/** 终点航道 homePos 0-4 的坐标；homePos 5 的完成棋子落在中心 */
export const LUDO_HOME_LANES: Record<number, readonly BoardCoord[]> = {
  1: [[7, 1], [7, 2], [7, 3], [7, 4], [7, 5]],
  2: [[1, 7], [2, 7], [3, 7], [4, 7], [5, 7]],
  3: [[7, 13], [7, 12], [7, 11], [7, 10], [7, 9]],
  4: [[13, 7], [12, 7], [11, 7], [10, 7], [9, 7]],
}

export const LUDO_CENTER: BoardCoord = [7, 7]

/** 机场区块：缩小到 4×4 角落，四个停机位均匀分布 */
export const LUDO_BASE_RECTS: Record<number, { row: number; col: number }> = {
  1: { row: 1, col: 1 },
  2: { row: 1, col: 10 },
  3: { row: 10, col: 10 },
  4: { row: 10, col: 1 },
}

/** 四个圆框落在 4×4 机场的最外圈，整体相对机场中心对称 */
export const LUDO_BASE_SLOTS: Record<number, readonly BoardCoord[]> = {
  1: [[1, 1], [1, 4], [4, 1], [4, 4]],
  2: [[1, 10], [1, 13], [4, 10], [4, 13]],
  3: [[10, 10], [10, 13], [13, 10], [13, 13]],
  4: [[10, 1], [10, 4], [13, 1], [13, 4]],
}

/**
 * 飞行捷径示意：按跑道索引连接相隔 12 格的两格。
 * 红 5→17、黄 18→30、蓝 31→43、绿 44→4（环形回绕），围成互不相交的四条直线。
 * 仅作棋盘标识，不改变后端走子规则。
 */
export interface LudoShortcut {
  seat: number
  fromPos: number
  toPos: number
}

export const LUDO_SHORTCUTS: readonly LudoShortcut[] = [
  { seat: 1, fromPos: 5, toPos: 17 },
  { seat: 2, fromPos: 18, toPos: 30 },
  { seat: 3, fromPos: 31, toPos: 43 },
  { seat: 4, fromPos: 44, toPos: 4 },
]

/** 座位对应的跑道分区颜色（与后端 colorOf(seatNo) 一致） */
export function ludoToneSeat(trackPos: number): number {
  return Math.floor(trackPos / 13) + 1
}
