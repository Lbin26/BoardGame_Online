/**
 * 便签墙数据模型与序列化。
 *
 * 便签数据存进草稿的 config_text 字段（草稿专属列，模拟工作台用的是另一条链路），
 * 不新增数据库列。用带版本标记的 JSON 包装，和旧的纯文本模拟配置区分开：
 *   - 解析到本模型的 JSON → 还原便签
 *   - 其它任意文本 → 作为一张「旧文本」便签兜底，避免历史草稿内容丢失
 */

/** 便签配色（纸色固定为浅色，深浅主题下都靠深色字保证可读性） */
export const STICKY_COLORS = [
  { key: 'yellow', label: '柠檬黄' },
  { key: 'pink', label: '樱花粉' },
  { key: 'blue', label: '天空蓝' },
  { key: 'green', label: '薄荷绿' },
  { key: 'purple', label: '薰衣草' },
] as const

export type StickyColor = (typeof STICKY_COLORS)[number]['key']

/** 便签形状：便签纸（卷角）/ 方形 / 圆形 / 圆角矩形 */
export const STICKY_SHAPES = [
  { key: 'sticky', label: '便签纸' },
  { key: 'square', label: '方形' },
  { key: 'circle', label: '圆形' },
  { key: 'round', label: '圆角' },
] as const

export type StickyShape = (typeof STICKY_SHAPES)[number]['key']

/** 单张便签：id 用字符串便于本地生成，坐标是相对画板左上角的像素值 */
export interface StickyNote {
  id: string
  text: string
  color: StickyColor
  shape: StickyShape
  x: number
  y: number
}

const BOARD_KIND = 'dicego-sticky-board'
const BOARD_VERSION = 2

interface StickyBoardData {
  kind: typeof BOARD_KIND
  version: number
  notes: StickyNote[]
}

function isStickyColor(value: unknown): value is StickyColor {
  return STICKY_COLORS.some((c) => c.key === value)
}

function isStickyShape(value: unknown): value is StickyShape {
  return STICKY_SHAPES.some((s) => s.key === value)
}

function normalizeNote(raw: unknown, index: number): StickyNote | null {
  if (!raw || typeof raw !== 'object') return null
  const n = raw as Record<string, unknown>
  return {
    id: typeof n.id === 'string' && n.id ? n.id : `note-${index + 1}`,
    text: typeof n.text === 'string' ? n.text : '',
    color: isStickyColor(n.color) ? n.color : 'yellow',
    // v1 数据没有 shape，按默认便签纸兼容
    shape: isStickyShape(n.shape) ? n.shape : 'sticky',
    x: Number.isFinite(n.x) ? (n.x as number) : 24,
    y: Number.isFinite(n.y) ? (n.y as number) : 24,
  }
}

/** 新建一张便签，位置由调用方按序号错开 */
export function createNote(index: number, shape: StickyShape = 'sticky'): StickyNote {
  return {
    id: `note-${Date.now()}-${index}`,
    text: '',
    color: STICKY_COLORS[index % STICKY_COLORS.length].key,
    shape,
    x: 24 + (index % 4) * 26,
    y: 24 + (index % 5) * 24,
  }
}

/** 便签数组 → 存库的 JSON 文本 */
export function serializeBoard(notes: StickyNote[]): string {
  const data: StickyBoardData = { kind: BOARD_KIND, version: BOARD_VERSION, notes }
  return JSON.stringify(data)
}

/** 存库文本 → 便签数组；旧版纯文本兜底成一张便签 */
export function parseBoard(raw: string | null | undefined): StickyNote[] {
  if (!raw) return []
  try {
    const data = JSON.parse(raw) as Partial<StickyBoardData>
    if (data && data.kind === BOARD_KIND && Array.isArray(data.notes)) {
      return data.notes
        .map((n, i) => normalizeNote(n, i))
        .filter((n): n is StickyNote => n !== null)
    }
  } catch {
    // 不是 JSON：按旧纯文本处理
  }
  return [{ id: 'legacy-text', text: raw, color: 'yellow', shape: 'sticky', x: 24, y: 24 }]
}
