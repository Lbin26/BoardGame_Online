/** 大富翁棋盘 40 格静态展示数据，索引与后端 MPTiles 严格对齐。 */

export type MpTileType =
  | 'GO' | 'PROPERTY' | 'RAILROAD' | 'UTILITY'
  | 'CHANCE' | 'COMMUNITY' | 'TAX' | 'JAIL' | 'FREE_PARKING' | 'GO_TO_JAIL'

export interface MpTileView {
  index: number
  name: string
  type: MpTileType
  color?: string
  price?: number
}

/**
 * 色组配色：刻意与玩家棋子色（红/黄/蓝/绿）区分开。
 * 玩家色走高饱和纯色（#E74C3C/#F1C40F/#3498DB/#2ECC71），
 * 地产色组走「低饱和 + 中性」的粉彩/灰调，避免同色干扰。
 */
export const COLOR_HEX: Record<string, string> = {
  BROWN: '#7B5E4A',
  LIGHT_BLUE: '#A8C8D8',
  PINK: '#D98CAD',
  ORANGE: '#E0A45E',
  RED: '#B5655E',
  YELLOW: '#D4C15A',
  GREEN: '#7BA98B',
  DARK_BLUE: '#5B6E9C',
  RAILROAD: '#4A4A4A',
  UTILITY: '#8B9A9E',
}

const P = (index: number, name: string, color: string, price: number): MpTileView =>
  ({ index, name, type: 'PROPERTY', color: COLOR_HEX[color], price })
const S = (index: number, name: string): MpTileView =>
  ({ index, name, type: 'RAILROAD', color: COLOR_HEX.RAILROAD, price: 200 })
const U = (index: number, name: string): MpTileView =>
  ({ index, name, type: 'UTILITY', color: COLOR_HEX.UTILITY, price: 150 })
const C = (index: number, name: string, type: MpTileType): MpTileView => ({ index, name, type })
const B = (index: number, name: string, type: MpTileType, price?: number): MpTileView => ({ index, name, type, price })

export const MP_TILES: MpTileView[] = [
  B(0, '起点', 'GO'),
  P(1, '地中海大道', 'BROWN', 60),
  C(2, '命运', 'COMMUNITY'),
  P(3, '波罗的海大道', 'BROWN', 60),
  B(4, '所得税', 'TAX', 200),
  S(5, '东方车站'),
  P(6, '东方大道', 'LIGHT_BLUE', 100),
  C(7, '机会', 'CHANCE'),
  P(8, '西方大道', 'LIGHT_BLUE', 100),
  P(9, '北方大道', 'LIGHT_BLUE', 120),
  B(10, '监狱·探监', 'JAIL'),
  P(11, '春熙路', 'PINK', 140),
  P(12, '解放路', 'PINK', 140),
  P(13, '中山路', 'PINK', 160),
  S(14, '南方车站'),
  P(15, '长江路', 'ORANGE', 180),
  C(16, '命运', 'COMMUNITY'),
  P(17, '黄河路', 'ORANGE', 180),
  P(18, '珠江路', 'ORANGE', 200),
  P(19, '北京路', 'RED', 220),
  B(20, '免费停车', 'FREE_PARKING'),
  P(21, '上海路', 'RED', 220),
  C(22, '机会', 'CHANCE'),
  P(23, '广州路', 'RED', 240),
  S(24, '西方车站'),
  P(25, '深圳路', 'YELLOW', 260),
  U(26, '电力公司'),
  P(27, '杭州路', 'YELLOW', 260),
  P(28, '南京路', 'YELLOW', 280),
  B(29, '入狱', 'GO_TO_JAIL'),
  P(30, '武汉路', 'GREEN', 300),
  P(31, '成都路', 'GREEN', 300),
  C(32, '命运', 'COMMUNITY'),
  P(33, '重庆路', 'GREEN', 320),
  S(34, '北方车站'),
  C(35, '机会', 'CHANCE'),
  P(36, '王府井', 'DARK_BLUE', 350),
  U(37, '自来水厂'),
  B(38, '奢侈品税', 'TAX', 100),
  P(39, '外滩', 'DARK_BLUE', 400),
]

/** 玩家棋子配色：前四位固定为红/黄/蓝/绿，后四位供 5-8 人局扩展。 */
export const PLAYER_COLORS = [
  '#E74C3C', // 1 红
  '#F1C40F', // 2 黄
  '#3498DB', // 3 蓝
  '#2ECC71', // 4 绿
  '#8E44AD', // 5 紫
  '#E67E22', // 6 橙
  '#1ABC9C', // 7 青
  '#EC5F9A', // 8 粉
]

/**
 * 口字环绕：把 0-39 映射到 11×11 棋盘外圈的 (行,列)，从右下角起点逆时针绕一圈。
 * 四角恰好落在 0=右下(起点)、10=左下(监狱)、20=左上(免费停车)、30=右上。
 * 返回的 row/col 为 0-based；CSS grid 使用时需 +1。
 */
export function tileGridPos(index: number): { row: number; col: number } {
  if (index <= 10) return { row: 10, col: 10 - index }       // 底边：右下 → 左下
  if (index <= 20) return { row: 20 - index, col: 0 }        // 左边：左下 → 左上
  if (index <= 30) return { row: 0, col: index - 20 }        // 顶边：左上 → 右上
  return { row: index - 30, col: 10 }                        // 右边：右上 → 右下前一格
}

/** 色组定义：供资产面板展示「街区收集情况」。索引与 MP_TILES 对齐。 */
export interface MpColorGroup {
  key: string
  name: string
  color: string
  tiles: number[]
}

export const COLOR_GROUPS: MpColorGroup[] = [
  { key: 'BROWN', name: '棕色', color: COLOR_HEX.BROWN, tiles: [1, 3] },
  { key: 'LIGHT_BLUE', name: '浅蓝', color: COLOR_HEX.LIGHT_BLUE, tiles: [6, 8, 9] },
  { key: 'PINK', name: '粉色', color: COLOR_HEX.PINK, tiles: [11, 12, 13] },
  { key: 'ORANGE', name: '橙色', color: COLOR_HEX.ORANGE, tiles: [15, 17, 18] },
  { key: 'RED', name: '红色', color: COLOR_HEX.RED, tiles: [19, 21, 23] },
  { key: 'YELLOW', name: '黄色', color: COLOR_HEX.YELLOW, tiles: [25, 27, 28] },
  { key: 'GREEN', name: '绿色', color: COLOR_HEX.GREEN, tiles: [30, 31, 33] },
  { key: 'DARK_BLUE', name: '深蓝', color: COLOR_HEX.DARK_BLUE, tiles: [36, 39] },
  { key: 'RAILROAD', name: '车站', color: COLOR_HEX.RAILROAD, tiles: [5, 14, 24, 34] },
  { key: 'UTILITY', name: '公用', color: COLOR_HEX.UTILITY, tiles: [26, 37] },
]
