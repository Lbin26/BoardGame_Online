import { describe, expect, it } from 'vitest'
import {
  ALL_ART_SLOTS,
  CARDS,
  CLEARINGS,
  DAY_PHASES,
  FACTION_SCHEDULES,
  CRAFTING_PIECES,
  FACTIONS,
  PANELS,
  MAP_VIEW_H,
  MAP_VIEW_W,
  PANEL_SLOTS,
  PATH_LINKS,
  PLAYER_SETUPS,
  RULE_DIGEST,
  SETUP_STEPS,
  WINTER_MAP,
  mapX,
  nodePiecePos,
  readySlotCount,
  slotUrl,
  type ArtSlot,
} from '@/constants/rootBoard'

describe('root board art slots', () => {
  it('registers unique slot ids across all groups', () => {
    const ids = ALL_ART_SLOTS.map((s) => s.id)
    expect(new Set(ids).size).toBe(ids.length)
    expect(ids.length).toBeGreaterThanOrEqual(17)
    const groups = new Set(ALL_ART_SLOTS.map((s) => s.group))
    expect([...groups].sort()).toEqual(['card', 'faction', 'hero', 'map', 'panel', 'piece'])
  })

  it('resolves absolute and relative paths, empty path means pending', () => {
    const mk = (path: string): ArtSlot => ({
      id: 'x', label: 'x', path, file: 'x.webp', spec: '', group: 'hero',
    })
    expect(slotUrl(mk('/posters/root.webp'))).toBe('/posters/root.webp')
    expect(slotUrl(mk('faction/marquise.webp'))).toBe('/art/root/faction/marquise.webp')
    expect(slotUrl(mk(''))).toBe('')
  })

  it('has the poster ready and reports pending slots for the rest', () => {
    expect(ALL_ART_SLOTS.find((s) => s.id === 'hero.poster')!.path).toBe('/posters/root.webp')
    expect(readySlotCount()).toBeGreaterThanOrEqual(1)
    expect(readySlotCount()).toBeLessThan(ALL_ART_SLOTS.length)
  })
})

describe('root board content', () => {
  it('describes the four base factions with unique boards', () => {
    expect(FACTIONS.map((f) => f.id)).toEqual(['marquise', 'eyrie', 'alliance', 'vagabond'])
    expect(new Set(FACTIONS.map((f) => f.slot.id)).size).toBe(4)
  })

  it('splits every faction schedule into dawn/day/night', () => {
    expect(DAY_PHASES.map((p) => p.label)).toEqual(['黎明', '白天', '夜晚'])
    expect(FACTION_SCHEDULES).toHaveLength(4)
    expect(FACTION_SCHEDULES.map((s) => s.factionCode)).toEqual(FACTIONS.map((f) => f.id.toUpperCase()))
    for (const s of FACTION_SCHEDULES) {
      for (const phase of ['dawn', 'day', 'night'] as const) {
        expect(s[phase].length).toBeGreaterThan(0)
        expect(s[phase].every((line) => !!line)).toBe(true)
      }
    }
  })

  it('registers all 16 character panel pages as ready art slots', () => {
    expect(PANELS).toHaveLength(16)
    expect(PANEL_SLOTS).toHaveLength(16)
    expect(new Set(PANELS.map((p) => p.page)).size).toBe(16)
    expect(PANELS.filter((p) => p.side === 'front')).toHaveLength(9)
    expect(new Set(PANEL_SLOTS.map((s) => s.id)).size).toBe(16)
    expect(PANEL_SLOTS.every((s) => !!s.path && s.group === 'panel')).toBe(true)
    expect(PANEL_SLOTS.every((s) => slotUrl(s).startsWith('/art/root/panel/'))).toBe(true)
    for (const f of FACTIONS) {
      expect(slotUrl(f.slot)).toBe(`/art/root/faction/${f.id}.webp`)
    }
  })

  it('registers 16 official card faces and fills the four suit slots', () => {
    expect(CARDS).toHaveLength(16)
    expect(new Set(CARDS.map((c) => c.key)).size).toBe(16)
    expect(CARDS.filter((c) => c.category === '支配卡')).toHaveLength(4)
    expect(CARDS.filter((c) => c.category === '伏击牌')).toHaveLength(4)
    expect(CARDS.every((c) => slotUrl(c.slot).startsWith('/art/root/library/card/'))).toBe(true)
    for (const s of ALL_ART_SLOTS.filter((x) => x.id.startsWith('card.'))) {
      expect(!!s.path).toBe(true)
    }
  })

  it('lays out the 1:1 sketched map: 13 clearings, 22 paths, 4 ruins', () => {
    expect(CLEARINGS).toHaveLength(13)
    expect(new Set(CLEARINGS.map((c) => c.id)).size).toBe(13)
    expect(PATH_LINKS).toHaveLength(22)
    expect(new Set(PATH_LINKS.map(([a, b]) => [a, b].sort().join('-'))).size).toBe(22)
    for (const c of CLEARINGS) {
      expect(['mouse', 'rabbit', 'fox']).toContain(c.suit)
      expect(c.slots).toBeGreaterThan(0)
      expect(c.r).toBeGreaterThan(0)
      expect(c.slotPos).toHaveLength(c.slots)
    }
    expect(CLEARINGS.filter((c) => c.ruin).map((c) => c.id)).toEqual(['c6', 'c7', 'c8', 'c11'])
    expect(new Set(CLEARINGS.map((c) => `${c.x}-${c.y}`)).size).toBe(13)
    const ids = new Set(CLEARINGS.map((c) => c.id))
    for (const [a, b] of PATH_LINKS) {
      expect(ids.has(a)).toBe(true)
      expect(ids.has(b)).toBe(true)
    }
    expect(PATH_LINKS.some(([a, b]) => (a === 'c5' && b === 'c12') || (a === 'c12' && b === 'c5'))).toBe(false)
  })

  it('uses a square map and keeps piece icons inside each node', () => {
    expect(MAP_VIEW_W).toBe(100)
    expect(MAP_VIEW_H).toBe(100)
    expect(mapX(42)).toBe(42)
    for (const c of CLEARINGS) {
      expect(c.x - c.r).toBeGreaterThan(0)
      expect(c.x + c.r).toBeLessThan(100)
      expect(c.y - c.r).toBeGreaterThan(0)
      expect(c.y + c.r).toBeLessThan(100)
      for (let i = 0; i < 6; i++) {
        const p = nodePiecePos(c, i)
        const dx = p.x - c.x
        const dy = p.y - c.y - 0.85
        expect(Math.hypot(dx, dy)).toBeLessThan(c.r)
      }
    }
  })

  it('digests the official law: victory, dominance, phases and battle', () => {
    const text = JSON.stringify(RULE_DIGEST)
    expect(text).toContain('30 点声望')
    expect(text).toContain('支配卡')
    expect(text).toContain('黎明')
    expect(text).toContain('战斗')
    expect(text).toContain('2025-10-08')
    expect(text).toContain('顺时针方向上离当前玩家最近的并列者获胜')
    for (const sec of RULE_DIGEST) {
      expect(sec.paragraphs.length + (sec.bullets?.length ?? 0)).toBeGreaterThan(0)
    }
  })
})

describe('root learning-to-play content', () => {
  it('covers the seven setup steps and four crafting pieces', () => {
    expect(SETUP_STEPS).toHaveLength(7)
    expect(SETUP_STEPS.join(' ')).toContain('54 张公共牌库')
    expect(SETUP_STEPS.join(' ')).toContain('猫侯爵')
    expect(CRAFTING_PIECES.map((c) => c.piece)).toEqual(['工坊', '巢穴', '同情标记', '锤子'])
  })

  it('documents 2/3/4-player setups and the winter map variant', () => {
    expect(PLAYER_SETUPS.map((p) => p.count)).toEqual(['2 人', '3 人', '4 人'])
    expect(PLAYER_SETUPS[0].tip).toContain('不使用支配卡')
    expect(JSON.stringify(WINTER_MAP)).toContain('河流')
    expect(JSON.stringify(WINTER_MAP)).toContain('花色标记')
  })
})
