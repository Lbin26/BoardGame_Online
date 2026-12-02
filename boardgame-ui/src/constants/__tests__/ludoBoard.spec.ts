import { describe, expect, it } from 'vitest'

import {
  LUDO_BASE_RECTS,
  LUDO_BASE_SLOTS,
  LUDO_BOARD_SIZE,
  LUDO_CENTER,
  LUDO_HOME_LANES,
  LUDO_SAFE_CELLS,
  LUDO_SHORTCUTS,
  LUDO_TRACK,
  ludoToneSeat,
} from '@/constants/ludoBoard'

const key = (coord: readonly number[]) => `${coord[0]},${coord[1]}`

describe('ludo board layout', () => {
  it('52 格环道不重复，四个安全格均匀相隔 13 格', () => {
    expect(LUDO_TRACK).toHaveLength(52)
    expect(new Set(LUDO_TRACK.map(key)).size).toBe(52)
    expect(LUDO_SAFE_CELLS).toEqual([0, 13, 26, 39])
    for (let i = 0; i < LUDO_SAFE_CELLS.length; i++) {
      const start = LUDO_SAFE_CELLS[i]
      const next = LUDO_SAFE_CELLS[(i + 1) % LUDO_SAFE_CELLS.length]
      expect((next - start + 52) % 52).toBe(13)
    }
  })

  it('所有坐标落在 15×15 棋盘内，且格类型互不重叠', () => {
    const track = new Set(LUDO_TRACK.map(key))
    const home = Object.values(LUDO_HOME_LANES).flat().map(key)
    const slots = Object.values(LUDO_BASE_SLOTS).flat().map(key)
    const all = [...track, ...home, ...slots, key(LUDO_CENTER)]
    expect(all.every((k) => {
      const [row, col] = k.split(',').map(Number)
      return row >= 0 && row < LUDO_BOARD_SIZE && col >= 0 && col < LUDO_BOARD_SIZE
    })).toBe(true)
    expect(new Set(all).size).toBe(all.length)
  })

  it('每个座位有 4 个停机位和 5 格终点航道，颜色分区与后端一致', () => {
    for (let seat = 1; seat <= 4; seat++) {
      expect(LUDO_BASE_SLOTS[seat]).toHaveLength(4)
      expect(LUDO_HOME_LANES[seat]).toHaveLength(5)
      const rect = LUDO_BASE_RECTS[seat]
      for (const [row, col] of LUDO_BASE_SLOTS[seat]) {
        expect(row).toBeGreaterThanOrEqual(rect.row)
        expect(row).toBeLessThan(rect.row + 4)
        expect(col).toBeGreaterThanOrEqual(rect.col)
        expect(col).toBeLessThan(rect.col + 4)
      }
      expect(ludoToneSeat(LUDO_SAFE_CELLS[seat - 1])).toBe(seat)
    }
  })

  it('四个圆框落在 4×4 机场外圈，整体与机场中心对齐', () => {
    for (let seat = 1; seat <= 4; seat++) {
      const [a, b, c, d] = LUDO_BASE_SLOTS[seat]
      const rect = LUDO_BASE_RECTS[seat]
      expect(a[0]).toBe(b[0])
      expect(c[0]).toBe(d[0])
      expect(a[0] + 3).toBe(c[0])
      expect(a[1]).toBe(c[1])
      expect(b[1]).toBe(d[1])
      expect(a[1] + 3).toBe(b[1])
      // 四个圆框中心的均值正好是 4×4 区块的中心
      expect((a[0] + b[0] + c[0] + d[0]) / 4).toBe(rect.row + 1.5)
      expect((a[1] + b[1] + c[1] + d[1]) / 4).toBe(rect.col + 1.5)
    }
  })

  it('捷径按跑道索引连接相隔 12 格：红 5-17、黄 18-30、蓝 31-43、绿 44-4', () => {
    expect(LUDO_SHORTCUTS).toEqual([
      { seat: 1, fromPos: 5, toPos: 17 },
      { seat: 2, fromPos: 18, toPos: 30 },
      { seat: 3, fromPos: 31, toPos: 43 },
      { seat: 4, fromPos: 44, toPos: 4 },
    ])
    for (const shortcut of LUDO_SHORTCUTS) {
      expect((shortcut.toPos - shortcut.fromPos + 52) % 52).toBe(12)
      expect(LUDO_TRACK[shortcut.fromPos]).toBeDefined()
      expect(LUDO_TRACK[shortcut.toPos]).toBeDefined()
    }
  })
})
