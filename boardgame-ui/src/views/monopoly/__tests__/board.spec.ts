import { describe, expect, it } from 'vitest'
import { MP_TILES, PLAYER_COLORS, tileGridPos } from '../board'

describe('大富翁棋盘口字环绕布局', () => {
  it('40 格坐标两两唯一，落在 11×11 外圈', () => {
    const seen = new Set<string>()
    for (let i = 0; i < 40; i++) {
      const { row, col } = tileGridPos(i)
      expect(row).toBeGreaterThanOrEqual(0)
      expect(row).toBeLessThanOrEqual(10)
      expect(col).toBeGreaterThanOrEqual(0)
      expect(col).toBeLessThanOrEqual(10)
      // 必须在边界上（外圈），不能落进中间 9×9
      expect(row === 0 || row === 10 || col === 0 || col === 10).toBe(true)
      const key = `${row},${col}`
      expect(seen.has(key), `格子 ${i} 坐标 ${key} 重复`).toBe(false)
      seen.add(key)
    }
    expect(seen.size).toBe(40)
  })

  it('四角对应起点/监狱/免费停车/右上角', () => {
    expect(tileGridPos(0)).toEqual({ row: 10, col: 10 })   // 起点：右下
    expect(tileGridPos(10)).toEqual({ row: 10, col: 0 })   // 监狱：左下
    expect(tileGridPos(20)).toEqual({ row: 0, col: 0 })    // 免费停车：左上
    expect(tileGridPos(30)).toEqual({ row: 0, col: 10 })   // 右上
    expect(MP_TILES[0].name).toBe('起点')
    expect(MP_TILES[10].name).toBe('监狱·探监')
    expect(MP_TILES[20].name).toBe('免费停车')
  })

  it('相邻格号在外圈上相邻（连续一圈）', () => {
    for (let i = 0; i < 40; i++) {
      const a = tileGridPos(i)
      const b = tileGridPos((i + 1) % 40)
      const manhattan = Math.abs(a.row - b.row) + Math.abs(a.col - b.col)
      expect(manhattan, `${i}→${i + 1} 不相邻`).toBe(1)
    }
  })

  it('玩家前四色为红黄蓝绿且与街区色不重复', () => {
    expect(PLAYER_COLORS.slice(0, 4)).toEqual(['#E74C3C', '#F1C40F', '#3498DB', '#2ECC71'])
    const tileColors = new Set(MP_TILES.map((t) => t.color).filter(Boolean))
    for (const c of PLAYER_COLORS.slice(0, 4)) expect(tileColors.has(c)).toBe(false)
  })
})
