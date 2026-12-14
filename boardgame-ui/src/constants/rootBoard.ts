/**
 * 茂林源记（Root）展示板块数据。
 *
 * 设计约定：所有游戏内美术资源以「素材槽（ArtSlot）」登记。后续拿到官方素材后，
 * 只需把图片放进 boardgame-ui/public/art/root/ 对应路径，并把下表 slot.path 从 ''
 * 改成实际路径即可，页面会自动从占位框切换为图片，无需改动组件。
 *
 * 规则内容来源：Root Base Law（Fifth Printing, 2020-07-13）官方规则书。
 * 角色面板来源：用户提供的《角色面板》PDF（16 页），已渲染为 WebP 并登记为 panel 组素材槽。
 * 卡面来源：LederCards/cards 仓库（Root 基础游戏 YAML + PNG），已转为 WebP。
 * 最新规则：LederCards/rules 仓库 content/rules/root/en-US/p16/rules.yml（更新于 2025-10-08）。
 */

export interface ArtSlot {
  /** 唯一键，占位框与素材文件名一一对应 */
  id: string
  /** 中文说明 */
  label: string
  /** 资源相对路径；'' 表示素材未到位（显示占位框） */
  path: string
  /** 建议图片文件名，便于后续投放 */
  file: string
  /** 建议尺寸/比例 */
  spec: string
  /** 所属区域 */
  group: 'hero' | 'map' | 'faction' | 'panel' | 'card' | 'piece'
}

/** 素材根路径（public 目录） */
export const ROOT_ART_BASE = '/art/root'

/** 把 slot 解析为可访问的 url；以 / 开头视为站外绝对路径；未到位返回空串 */
export function slotUrl(slot: ArtSlot): string {
  if (!slot.path) return ''
  return slot.path.startsWith('/') ? slot.path : `${ROOT_ART_BASE}/${slot.path}`
}

/** 顶部区域素材槽 */
export const HERO_SLOTS: ArtSlot[] = [
  {
    id: 'hero.poster',
    label: '官方封面海报（已落位）',
    // 用户提供的海报已放入 public/posters/root.webp，绝对路径直接引用
    path: '/posters/root.webp',
    file: 'posters/root.webp',
    spec: '400×400 以上 · WebP · 已就位',
    group: 'hero',
  },
  {
    id: 'hero.banner',
    label: '板块顶部横幅',
    path: '',
    file: 'hero/banner.webp',
    spec: '1600×480 · 横版 WebP',
    group: 'hero',
  },
]

/**
 * 版图拓扑：1:1 复刻用户线稿，13 处清空地、22 条道路。
 * 坐标 0-100，正方形 100×100 视口，x 不再缩放，圆保持正圆。
 * 方块为建筑槽，菱形为遗迹；棋子按圆内 3×2 网格落位，id/名称/花色沿用原有数据。
 */
export interface ClearingNode {
  id: string
  name: string
  suit: 'mouse' | 'rabbit' | 'fox'
  slots: number
  x: number
  y: number
  /** 半径（以 0-100 的 y 单位计） */
  r: number
  ruin: boolean
  /** 方块相对圆心的偏移，单位为半径比例 */
  slotPos: [number, number][]
  ruinPos?: [number, number]
}

export const CLEARINGS: ClearingNode[] = [
  { id: 'c1', name: '白鼠原', suit: 'mouse', slots: 1, x: 16, y: 13, r: 8, ruin: false, slotPos: [[0, 0]] },
  { id: 'c2', name: '狐径', suit: 'fox', slots: 2, x: 50, y: 12, r: 6.5, ruin: false, slotPos: [[0.35, -0.45], [-0.35, 0.35]] },
  { id: 'c3', name: '兔丘', suit: 'rabbit', slots: 2, x: 84, y: 16, r: 8.5, ruin: false, slotPos: [[0.35, -0.3], [-0.35, 0.3]] },
  { id: 'c4', name: '鼠巢', suit: 'mouse', slots: 1, x: 30, y: 30, r: 7, ruin: false, slotPos: [[0, 0]] },
  { id: 'c6', name: '小鼠林', suit: 'mouse', slots: 1, x: 58, y: 30, r: 7.5, ruin: true, ruinPos: [0, -0.45], slotPos: [[0, 0.35]] },
  { id: 'c9', name: '狐溪', suit: 'fox', slots: 2, x: 13, y: 51, r: 8, ruin: false, slotPos: [[-0.3, -0.35], [0.15, 0.4]] },
  { id: 'c5', name: '长兔谷', suit: 'rabbit', slots: 3, x: 38, y: 51, r: 8.5, ruin: false, slotPos: [[0, -0.45], [-0.4, 0.35], [0.4, 0.35]] },
  { id: 'c7', name: '赤狐岭', suit: 'fox', slots: 1, x: 64, y: 54, r: 8, ruin: true, ruinPos: [0.3, -0.4], slotPos: [[-0.35, 0.4]] },
  { id: 'c8', name: '兔穴', suit: 'rabbit', slots: 1, x: 88, y: 50, r: 7.5, ruin: true, ruinPos: [-0.35, 0], slotPos: [[0.4, 0]] },
  { id: 'c10', name: '月兔坪', suit: 'rabbit', slots: 1, x: 15, y: 82, r: 7.5, ruin: false, slotPos: [[0, 0]] },
  { id: 'c11', name: '鼠王庭', suit: 'mouse', slots: 2, x: 40, y: 84, r: 8.5, ruin: true, ruinPos: [0, -0.45], slotPos: [[-0.35, 0.4], [0.35, 0.4]] },
  { id: 'c13', name: '灰松鼠岗', suit: 'mouse', slots: 1, x: 66, y: 85, r: 7.5, ruin: false, slotPos: [[0, 0]] },
  { id: 'c12', name: '火狐坡', suit: 'fox', slots: 1, x: 89, y: 85, r: 8, ruin: false, slotPos: [[0, 0]] },
]

/** 道路连线（清空地 id 对），与后端 RootBoard.PATHS 一致，共 22 条 */
export const PATH_LINKS: [string, string][] = [
  ['c1', 'c2'], ['c2', 'c3'], ['c1', 'c4'], ['c4', 'c2'],
  ['c1', 'c9'], ['c4', 'c9'], ['c4', 'c6'], ['c6', 'c3'],
  ['c6', 'c5'], ['c6', 'c7'], ['c9', 'c5'], ['c9', 'c10'],
  ['c5', 'c10'], ['c5', 'c7'], ['c7', 'c8'], ['c7', 'c11'],
  ['c7', 'c12'], ['c3', 'c8'], ['c8', 'c12'], ['c10', 'c11'],
  ['c11', 'c13'], ['c13', 'c12'],
]

/** SVG 视口：正方形 100×100，与 1:1 容器匹配，圆和格子都不被拉伸 */
export const MAP_VIEW_W = 100
export const MAP_VIEW_H = 100
export const mapX = (x: number): number => x

const SLOT_W = 3
const SLOT_H = 2.4
const RUIN_R = 1.9

export function nodeSlotRect(c: ClearingNode, p: [number, number]) {
  return { x: mapX(c.x) + p[0] * c.r - SLOT_W / 2, y: c.y + p[1] * c.r - SLOT_H / 2 }
}

export function nodeRuinPath(c: ClearingNode): string {
  const [dx, dy] = c.ruinPos ?? [0, 0]
  const cx = mapX(c.x) + dx * c.r
  const cy = c.y + dy * c.r
  return `M ${cx} ${cy - RUIN_R} L ${cx + RUIN_R} ${cy} L ${cx} ${cy + RUIN_R} L ${cx - RUIN_R} ${cy} Z`
}

/** 棋子落位：圆内 3×2 网格，保证 emoji 图标完整落在节点区域格子里 */
const PIECE_GRID: [number, number][] = [
  [-0.35, 0.02], [0, 0.02], [0.35, 0.02],
  [-0.35, 0.42], [0, 0.42], [0.35, 0.42],
]
export function nodePiecePos(c: ClearingNode, i: number) {
  const [dx, dy] = PIECE_GRID[i % PIECE_GRID.length]
  return { x: mapX(c.x) + dx * c.r, y: c.y + dy * c.r + 0.85 }
}

/** 花色展示元数据：emoji、中文、CSS 色 */
export const SUIT_META: Record<string, { emoji: string; zh: string; color: string }> = {
  mouse: { emoji: '🐭', zh: '鼠', color: '#8a7f72' },
  rabbit: { emoji: '🐰', zh: '兔', color: '#c98b3f' },
  fox: { emoji: '🦊', zh: '狐', color: '#c5553a' },
  bird: { emoji: '🐦', zh: '鸟（万能）', color: '#3f7fd9' },
}

/** 森林槽（清空地围成的区域） */
export const FOREST_SLOTS: ArtSlot[] = [
  { id: 'map.forest.1', label: '森林 A', path: '', file: 'map/forest-a.webp', spec: '透明底纹样', group: 'map' },
  { id: 'map.forest.2', label: '森林 B', path: '', file: 'map/forest-b.webp', spec: '透明底纹样', group: 'map' },
  { id: 'map.forest.3', label: '森林 C', path: '', file: 'map/forest-c.webp', spec: '透明底纹样', group: 'map' },
  { id: 'map.forest.4', label: '森林 D', path: '', file: 'map/forest-d.webp', spec: '透明底纹样', group: 'map' },
]

/** 清空地通用槽（12 处共用一张清空地图案，按花色着色由 CSS 处理） */
export const CLEARING_SLOT: ArtSlot = {
  id: 'map.clearing',
  label: '清空地底图',
  path: '',
  file: 'map/clearing.webp',
  spec: '正方形 · 透明底',
  group: 'map',
}

export const RIVER_SLOT: ArtSlot = {
  id: 'map.river',
  label: '河流纹样',
  path: '',
  file: 'map/river.webp',
  spec: '斜向贯穿 · 透明底',
  group: 'map',
}

export const BOARD_BASE_SLOT: ArtSlot = {
  id: 'map.base',
  label: '版图底板',
  path: '',
  file: 'map/base.webp',
  spec: '1200×1200 · 正方形森林纸张质感',
  group: 'map',
}

/** 四大派系（基础游戏） */
export interface FactionInfo {
  id: string
  name: string
  en: string
  icon: string
  summary: string
  score: string
  slot: ArtSlot
}

export const FACTIONS: FactionInfo[] = [
  {
    id: 'marquise',
    name: '猫侯爵',
    en: 'Marquise de Cat',
    icon: '🐈',
    summary: '占据森林建立锯木场、工坊与征兵处。同类建筑越多，单次建造得分越高，但必须维持连通的木材经济。',
    score: '建造建筑 · 同类连锁递增',
    slot: { id: 'faction.marquise', label: '猫侯爵派系板', path: 'faction/marquise.webp', file: 'faction/marquise.webp', spec: '面板标题裁切 · 已就位', group: 'faction' },
  },
  {
    id: 'eyrie',
    name: '鹰王朝',
    en: 'Eyrie Dynasties',
    icon: '🦅',
    summary: '夜晚按场上巢穴数得分，但受「法令」约束：每回合必须完成法令上所有行动，否则陷入动荡、失去分数并更换领袖。',
    score: '夜晚按巢穴数计分',
    slot: { id: 'faction.eyrie', label: '鹰王朝派系板', path: 'faction/eyrie.webp', file: 'faction/eyrie.webp', spec: '面板标题裁切 · 已就位', group: 'faction' },
  },
  {
    id: 'alliance',
    name: '林地联盟',
    en: 'Woodland Alliance',
    icon: '🐇',
    summary: '在清空地传播同情并积累民意，黎明发动起义建立基地。作为防守方时掷高骰、游击战反制强权。',
    score: '传播同情 · 起义建基地',
    slot: { id: 'faction.alliance', label: '林地联盟派系板', path: 'faction/alliance.webp', file: 'faction/alliance.webp', spec: '面板标题裁切 · 已就位', group: 'faction' },
  },
  {
    id: 'vagabond',
    name: '流浪者',
    en: 'Vagabond',
    icon: '🦝',
    summary: '以背包里的物品行动：探索遗迹、完成任务、援助他人改善关系。4 人以上可与最弱玩家结盟共享胜利。',
    score: '改善关系 · 任务 · 拆除敌子',
    slot: { id: 'faction.vagabond', label: '流浪者派系板', path: 'faction/vagabond.webp', file: 'faction/vagabond.webp', spec: '面板标题裁切 · 已就位', group: 'faction' },
  },
]

/**
 * 时段：官方 Birdsong / Daylight / Evening 在本平台按「黎明 / 白天 / 夜晚」展示。
 * 顺序即一回合内的行动流程，规则页图鉴与对局页左侧栏共用。
 */
export const DAY_PHASES = [
  { key: 'DAWN', label: '黎明', icon: '🌅', desc: '自动结算派系效果与支配判定' },
  { key: 'DAY', label: '白天', icon: '☀️', desc: '执行本派系的主要行动' },
  { key: 'NIGHT', label: '夜晚', icon: '🌙', desc: '计分、抽牌、弃牌，交给下一位' },
] as const

export type DayPhaseKey = (typeof DAY_PHASES)[number]['key']

/** 四派系日程：每个时段具体做什么，兼顾官方规则与本平台精简引擎 */
export interface FactionSchedule {
  factionCode: 'MARQUISE' | 'EYRIE' | 'ALLIANCE' | 'VAGABOND'
  name: string
  icon: string
  dawn: string[]
  day: string[]
  night: string[]
}

export const FACTION_SCHEDULES: FactionSchedule[] = [
  {
    factionCode: 'MARQUISE',
    name: '猫侯爵',
    icon: '🐈',
    dawn: ['每座建筑产 1 点木材（官方为每座锯木场 1 点）', '检查支配胜利条件'],
    day: ['3 点行动：搜刮 / 制作 / 行军 / 建造 / 布置 / 战斗', '建造消耗木材；同类建筑越多，单次建造得分越高'],
    night: ['按同类建筑连锁计分：第 n 座得 n 分', '抽 1 张牌，手牌弃至 5 张'],
  },
  {
    factionCode: 'EYRIE',
    name: '鹰王朝',
    icon: '🦅',
    dawn: ['每座己方巢穴补 1 名士兵（官方为按法令加牌）', '检查支配胜利条件'],
    day: ['3 点行动：搜刮 / 制作 / 行军 / 建造 / 布置 / 战斗', '官方规则须按法令从左到右完成所有行动'],
    night: ['按场上巢穴数计分', '抽牌弃牌；法令未完成则陷入动荡'],
  },
  {
    factionCode: 'ALLIANCE',
    name: '林地联盟',
    icon: '🐇',
    dawn: ['3 个同情可起义：建 1 座基地并得 3 声望', '检查支配胜利条件'],
    day: ['3 点行动：搜刮 / 制作 / 行军 / 布置 / 战斗', '在清空地布置同情；防守战斗掷高骰'],
    night: ['每座基地 2 分，每 3 个同情 1 分', '抽牌弃牌'],
  },
  {
    factionCode: 'VAGABOND',
    name: '流浪者',
    icon: '🦝',
    dawn: ['翻正背包物品，获得 1–2 件物品（本平台简化）', '滑行最多 3 次，可穿越森林（官方规则）'],
    day: ['3 点行动：搜刮 / 制作 / 行军 / 战斗 / 探索遗迹', '不受统治者限制，可进入森林与遗迹'],
    night: ['每 2 件物品得 1 声望', '夜晚休整修复物品；抽牌弃牌'],
  },
]

/** 按派系码取日程；未入座时回退到通用流程 */
export function scheduleOf(factionCode?: string | null): FactionSchedule | null {
  return FACTION_SCHEDULES.find((s) => s.factionCode === factionCode) ?? null
}

/** 角色面板图鉴：用户提供的《角色面板》PDF 共 16 页，正面为可游玩面板，背面为布置与配件清单 */
export interface PanelInfo {
  key: string
  name: string
  en: string
  side: 'front' | 'back'
  page: number
  note: string
  slot: ArtSlot
}

const panel = (
  key: string,
  name: string,
  en: string,
  side: 'front' | 'back',
  page: number,
  note: string,
): PanelInfo => ({
  key,
  name,
  en,
  side,
  page,
  note,
  slot: {
    id: `panel.${key}.${side}`,
    label: `${name}面板 · ${side === 'front' ? '正面' : '背面'}`,
    path: `panel/${key}-${side}.webp`,
    file: `panel/${key}-${side}.webp`,
    spec: `1100×853 · PDF 第 ${page} 页 · 已就位`,
    group: 'panel',
  },
})

export const PANELS: PanelInfo[] = [
  panel('marquise', '猫侯爵', 'Marquise de Cat', 'front', 1, '锯木场 / 工坊 / 征兵处与要塞，工业扩张的核心面板。'),
  panel('marquise', '猫侯爵', 'Marquise de Cat', 'back', 2, '配件清单、难度评价与开局布置（Setup A）。'),
  panel('eyrie', '鹰王朝', 'Eyrie Dynasties', 'front', 3, '法令轨、巢穴轨与领袖卡位，动荡机制的载体。'),
  panel('eyrie', '鹰王朝', 'Eyrie Dynasties', 'back', 4, '配件清单、难度评价与开局布置（Setup B）。'),
  panel('alliance', '林地联盟', 'Woodland Alliance', 'front', 5, '同情轨、民意轨与基地轨，游击战与起义面板。'),
  panel('alliance', '林地联盟', 'Woodland Alliance', 'back', 6, '配件清单、难度评价与开局布置（Setup C）。'),
  panel('vagabond-a', '流浪者 · 甲', 'Vagabond A', 'front', 7, '物品栏、关系轨与任务区，基础版流浪者面板。'),
  panel('vagabond-a', '流浪者 · 甲', 'Vagabond A', 'back', 8, '配件清单、难度评价与开局布置（Setup D）。'),
  panel('vagabond-b', '流浪者 · 乙', 'Vagabond B', 'front', 9, '另一版流浪者面板，起始物品与任务区排布略有差异。'),
  panel('vagabond-b', '流浪者 · 乙', 'Vagabond B', 'back', 10, '配件清单、难度评价与开局布置（Setup E）。'),
  panel('riverfolk', '河岸商会', 'Riverfolk Company', 'front', 11, '贸易与佣兵面板，河流沿线的商业势力。'),
  panel('riverfolk', '河岸商会', 'Riverfolk Company', 'back', 12, '配件清单、难度评价与开局布置（Setup G）。'),
  panel('lizard', '蜥蜴教团', 'The Lizard Cult', 'front', 13, '花园与背叛轨，以卡牌交换与侍僧运转的教团。'),
  panel('lizard', '蜥蜴教团', 'The Lizard Cult', 'back', 14, '配件清单、难度评价与开局布置（Setup F）。'),
  panel('mechanical-a', '机械侯爵 · 甲', 'Mechanical Marquise A', 'front', 15, '自动机对手面板，按命令卡序列行动。'),
  panel('mechanical-b', '机械侯爵 · 乙', 'Mechanical Marquise B', 'front', 16, '机械侯爵的另一种版式，含合作模式补充说明。'),
]

export const PANEL_SLOTS: ArtSlot[] = PANELS.map((p) => p.slot)

/** 卡牌花色槽 */
/** 四种花色示例卡：采用 LederCards/cards 官方卡面（支配卡） */
export const SUIT_SLOTS: ArtSlot[] = [
  { id: 'card.bird', label: '鸟牌（万能）· 支配', path: 'library/card/card-dominancebird.webp', file: 'library/card/card-dominancebird.webp', spec: '支配卡 · 已就位', group: 'card' },
  { id: 'card.fox', label: '狐牌 · 支配', path: 'library/card/card-dominancefox.webp', file: 'library/card/card-dominancefox.webp', spec: '支配卡 · 已就位', group: 'card' },
  { id: 'card.rabbit', label: '兔牌 · 支配', path: 'library/card/card-dominancebunny.webp', file: 'library/card/card-dominancebunny.webp', spec: '支配卡 · 已就位', group: 'card' },
  { id: 'card.mouse', label: '鼠牌 · 支配', path: 'library/card/card-dominancemouse.webp', file: 'library/card/card-dominancemouse.webp', spec: '支配卡 · 已就位', group: 'card' },
]

/**
 * 卡面图鉴：数据来自 LederCards/cards 的 content/card-data/root/en-US/rootbasegame.yml，
 * 卡面图片来自同仓库 content/card-images/root/en-US/，已转为 WebP。
 */
export interface CardInfo {
  key: string
  name: string
  nameZh: string
  category: '支配卡' | '伏击牌' | '制作卡'
  suit: 'bird' | 'bunny' | 'fox' | 'mouse'
  text: string
  slot: ArtSlot
}

const cardInfo = (
  key: string,
  name: string,
  nameZh: string,
  category: CardInfo['category'],
  suit: CardInfo['suit'],
  text: string,
): CardInfo => ({
  key,
  name,
  nameZh,
  category,
  suit,
  text,
  slot: {
    id: `card.gallery.${key}`,
    label: `${nameZh} · ${name}`,
    path: `library/card/${key}.webp`,
    file: `library/card/${key}.webp`,
    spec: '537×749 · 官方卡面 · 已就位',
    group: 'card',
  },
})

export const CARDS: CardInfo[] = [
  cardInfo('card-dominancebird', 'Dominance', '支配（鸟）', '支配卡', 'bird', '至少 10 VP 时可在白天激活；黎明时控制位于对角的两处清空地即获胜。'),
  cardInfo('card-dominancebunny', 'Dominance', '支配（兔）', '支配卡', 'bunny', '至少 10 VP 时可在白天激活；黎明时控制 3 处兔花色清空地即获胜。'),
  cardInfo('card-dominancefox', 'Dominance', '支配（狐）', '支配卡', 'fox', '至少 10 VP 时可在白天激活；黎明时控制 3 处狐花色清空地即获胜。'),
  cardInfo('card-dominancemouse', 'Dominance', '支配（鼠）', '支配卡', 'mouse', '至少 10 VP 时可在白天激活；黎明时控制 3 处鼠花色清空地即获胜。'),
  cardInfo('card-ambushbird', 'Ambush!', '伏击！（鸟）', '伏击牌', 'bird', '战斗开始时防守方可打出，立即造成 2 点伤害；攻击方打出同花色伏击可取消。'),
  cardInfo('card-ambushbunny', 'Ambush!', '伏击！（兔）', '伏击牌', 'bunny', '战斗开始时防守方可打出，立即造成 2 点伤害；攻击方打出同花色伏击可取消。'),
  cardInfo('card-ambushfox', 'Ambush!', '伏击！（狐）', '伏击牌', 'fox', '战斗开始时防守方可打出，立即造成 2 点伤害；攻击方打出同花色伏击可取消。'),
  cardInfo('card-ambushmouse', 'Ambush!', '伏击！（鼠）', '伏击牌', 'mouse', '战斗开始时防守方可打出，立即造成 2 点伤害；攻击方打出同花色伏击可取消。'),
  cardInfo('card-armorers', 'Armorers', '甲匠', '制作卡', 'bird', '战斗中可弃置此牌，忽略本场战斗中掷骰造成的全部伤害。'),
  cardInfo('card-bakesale', 'Bake Sale', '烘焙义卖', '制作卡', 'bunny', '制作后获得 3 声望，然后弃置此牌。'),
  cardInfo('card-crossbowbird', 'Crossbow', '弩（鸟）', '制作卡', 'bird', '制作后获得弩物品，可在战斗中使用。'),
  cardInfo('card-foxfolksteel', 'Foxfolk Steel', '狐族之钢', '制作卡', 'fox', '制作后获得「剑」物品与 2 声望，然后弃置此牌。'),
  cardInfo('card-rootteabunny', 'Root Tea', '根茶（兔）', '制作卡', 'bunny', '制作后获得茶物品，流浪者可用茶额外翻正物品。'),
  cardInfo('card-royalclaim', 'Royal Claim', '王室宣言', '制作卡', 'bird', '黎明时可弃置此牌，按你控制的清空地数量获得分数。'),
  cardInfo('card-scoutingparty', 'Scouting Party', '侦察队', '制作卡', 'mouse', '作为攻击方参与战斗时，不受伏击牌影响。'),
  cardInfo('card-sword', 'Sword', '剑', '制作卡', 'mouse', '制作后获得「剑」物品与 2 声望，然后弃置此牌。'),
]

export const CARD_SLOTS: ArtSlot[] = CARDS.map((c) => c.slot)

/** 棋子/标记槽 */
export const PIECE_SLOTS: ArtSlot[] = [
  { id: 'piece.warrior', label: '士兵棋子', path: '', file: 'piece/warrior.webp', spec: '透明底 · 正面', group: 'piece' },
  { id: 'piece.building', label: '建筑标记', path: '', file: 'piece/building.webp', spec: '透明底', group: 'piece' },
  { id: 'piece.token', label: '标记物', path: '', file: 'piece/token.webp', spec: '透明底', group: 'piece' },
  { id: 'piece.item', label: '物品标记', path: '', file: 'piece/item.webp', spec: '透明底', group: 'piece' },
]

/** 所有素材槽汇总（用于清单表统计） */
export const ALL_ART_SLOTS: ArtSlot[] = [
  ...HERO_SLOTS,
  BOARD_BASE_SLOT,
  CLEARING_SLOT,
  RIVER_SLOT,
  ...FOREST_SLOTS,
  ...FACTIONS.map((f) => f.slot),
  ...PANEL_SLOTS,
  ...SUIT_SLOTS,
  ...CARD_SLOTS,
  ...PIECE_SLOTS,
]

/** 已到位数量 */
export function readySlotCount(slots: ArtSlot[] = ALL_ART_SLOTS): number {
  return slots.filter((s) => !!s.path).length
}

/** 入门设置流程（官方 Learning to Play 第 4 页） */
export const SETUP_STEPS: string[] = [
  '按人数确定派系：3 人局移除流浪者；2 人局再移除林地联盟（组合详见规则页）。',
  '每位玩家选一块派系板，取走该派系的全部配件；把计分标记放到计分轨的 0 格。',
  '洗匀 54 张公共牌库，每人发 3 张。注意不要把派系专属牌混进公共牌库。',
  '在版图标有 R 的四个槽位各放一个遗迹标记。',
  '把 12 个物品标记按种类放到版图上方的物品供给区。',
  '分发 16 张派系概览卡，并把两颗定制骰子放在版图旁。',
  '按 猫侯爵 → 鹰王朝 → 林地联盟 → 流浪者 的顺序，各玩家按派系板背面说明完成布置。',
]

/** 各派系的制作件（Learning to Play 第 7 页） */
export const CRAFTING_PIECES: { faction: string; piece: string }[] = [
  { faction: '猫侯爵', piece: '工坊' },
  { faction: '鹰王朝', piece: '巢穴' },
  { faction: '林地联盟', piece: '同情标记' },
  { faction: '流浪者', piece: '锤子' },
]

/** 人数配置与推荐（Learning to Play 第 22 页） */
export const PLAYER_SETUPS: { count: string; factions: string; tip: string }[] = [
  {
    count: '2 人',
    factions: '猫侯爵 vs 鹰王朝（推荐入门）',
    tip: '不使用支配卡。建议连打两局、每局约 30–45 分钟，交换派系后把两局分数相加定胜负。',
  },
  {
    count: '3 人',
    factions: '默认：猫侯爵 / 鹰王朝 / 林地联盟',
    tip: '移除流浪者；联盟与猫侯爵都要提防对手用支配卡提前取胜。',
  },
  {
    count: '4 人',
    factions: '四大派系全部登场',
    tip: '版图最拥挤：猫侯爵须分兵维持治安，流浪者需谨慎选择盟友，避免制造自己无法控制的局面。',
  },
]

/** 进阶变体：冬季地图（Learning to Play 第 23 页） */
export const WINTER_MAP = {
  title: '冬季地图（进阶）',
  paragraphs: [
    '秋季地图的背面是冬季地图，可用任意派系组合游玩，但官方仅推荐有经验的玩家尝试。',
    '布置前先把 12 枚花色标记背面朝上洗匀，在每处清空地旁各放一枚，然后全部翻正，再按常规流程设置。遗迹位置与秋季地图不同。',
  ],
  bullets: [
    '冬季地图上河流会把森林像道路一样分割开（与秋季版「河流仅作装饰」的规则不同）。',
    '清空地花色随机，会改变各派系的强弱，选派系时要结合地图形状判断。',
  ],
}

/** 规则精要（按官方 Law 章节归纳） */
export const RULE_DIGEST: { title: string; paragraphs: string[]; bullets?: string[] }[] = [
  {
    title: '游戏目标与胜利',
    paragraphs: [
      '率先获得 30 点声望（VP）的玩家立即获胜；若多人同时达到 30 点，顺时针方向上离当前玩家最近的并列者获胜（含当前玩家）。',
      '手牌中的 4 张支配卡提供另一条路径：至少 10 VP 时可在白天激活并移走计分标记，此后不再靠分数取胜；达成对应控制条件后于下次黎明立即获胜。',
    ],
    bullets: [
      '鼠 / 兔 / 狐支配：黎明时控制 3 个同花色清空地即获胜。',
      '鸟支配：黎明时控制位于地图对角的两处清空地即获胜。',
      '支配卡若被弃置会放到地图旁成为可用牌，可花同花色牌收入手牌；已激活的支配卡不能被移走或替换。',
    ],
  },
  {
    title: '回合结构：黎明 → 白天 → 夜晚',
    paragraphs: ['每位玩家的回合依次经过三个阶段，全部完成后交给顺时针下一位玩家。'],
    bullets: [
      '黎明（Birdsong）：执行派系专属的开局效果，如猫放置木材、鹰追加法令、联盟传播同情/起义。',
      '白天（Daylight）：制作卡牌、移动、战斗、建造等主要行动，各派系行动次数与方式不同。',
      '夜晚（Evening / 黄昏）：按派系方式计分、抽牌并弃到手牌上限（通常为 5 张）。',
    ],
  },
  {
    title: '地图与卡牌',
    paragraphs: [
      '林地版图由道路连接的清空地组成，清空地之间的闭合区域是森林；河流默认不是道路。清空地有花色与若干建筑槽位，带 R 标记的槽位起始放有遗迹。',
      '规则、卡牌共四种花色：鸟、狐、兔、鼠。鸟牌是万能牌，可当作任意花色使用（但被要求弃鸟牌时不能用其他花色代替）。牌库中另有 5 张伏击牌（鼠 / 兔 / 狐各 1、鸟 2）和 4 张支配卡。',
    ],
  },
  {
    title: '关键行动',
    paragraphs: ['白天可执行的行动由派系决定，但以下三类核心行动的规则对所有派系通用。'],
    bullets: [
      '制作（Craft）：激活卡牌左下角对应花色的制作件，获得即时或持续效果并计入卡面 VP。',
      '移动（Move）：从一处清空地移动到相邻清空地，且必须控制起点或终点之一。',
      '战斗（Battle）：① 防守方可打伏击牌造成 2 点伤害（攻击方可打同花色伏击抵消）；② 使用掷骰前效果；③ 双方各掷两骰，攻击方取高、防守方取低；④ 使用掷骰后效果；⑤ 统计伤害；⑥ 承受方先移除士兵、再移除建筑或标记（每移除一处敌方建筑/标记得 1 VP）。',
    ],
  },
  {
    title: '计分通用规则',
    paragraphs: [
      '各派系有独立的得分方式；此外，任何派系移除敌方建筑或标记得 1 VP，制作物品时获得卡牌标注的 VP。',
      '清空地的统治者是该地士兵与建筑总数最多的玩家；平局则无人统治。标记与棋子不计入统治判定。',
    ],
  },
  {
    title: '最新规则校正（2025-10-08）',
    paragraphs: [
      '来自 LederCards/rules 维护的最新英文规则（2025-10-08 更新）。当与 2020 版 PDF 或《Learning to Play》冲突时，以下列约定为准。',
    ],
    bullets: [
      '优先级：卡牌 > 规则书 > 教学手册；通用规则与派系规则冲突时，优先派系规则。',
      '“不能（cannot）”是绝对的，除非明确允许，否则不可覆盖；行动不需要其他玩家同意。',
      '单次掷骰造成的伤害不能超过该清空地中己方士兵数，额外伤害不受此限；防守方没有士兵时攻击方额外造成 1 点伤害。',
      '同时结算的移除先全部移除，再触发效果；承受伤害的一方可决定自己棋子与建筑/标记的移除顺序。',
      '派系组合可用「影响力值（Reach）」判断：2 人 ≥17、3 人 ≥18、4 人 ≥21；若有 5 个以上抢角派系，必须使用进阶布置。',
    ],
  },
]
