import { describe, expect, it } from 'vitest'
import { LIBRARY_ASSETS } from '@/constants/rootLibrary'
import { PANELS } from '@/constants/rootBoard'
import {
  CARD_TRANSLATIONS,
  PANEL_GUIDES,
  cardTranslation,
  panelGuide,
} from '@/constants/rootTranslations'

describe('Root 素材中文翻译', () => {
  it('图鉴中每张卡牌都有中文名与译文', () => {
    const cardAssets = LIBRARY_ASSETS.filter((a) => a.category === 'card')
    expect(cardAssets.length).toBeGreaterThan(0)
    for (const asset of cardAssets) {
      const tr = cardTranslation(asset.id)
      expect(tr, `缺少卡牌译文: ${asset.id}`).not.toBeNull()
      expect(tr!.name.length).toBeGreaterThan(0)
      expect(tr!.text.length).toBeGreaterThan(0)
      expect(CARD_TRANSLATIONS[asset.id]).toBe(tr)
    }
  })

  it('每张卡牌译文都有合法类别', () => {
    for (const tr of Object.values(CARD_TRANSLATIONS)) {
      expect(['dominance', 'ambush', 'craft', 'ext']).toContain(tr.kind)
    }
  })

  it('未登记的 id 返回 null', () => {
    expect(cardTranslation('card-not-exist')).toBeNull()
  })

  it('16 页角色面板都有逐条中文译文', () => {
    expect(PANELS.length).toBe(16)
    for (const p of PANELS) {
      const key = `${p.key}-${p.side}`
      const guide = panelGuide(key)
      expect(guide, `缺少面板译文: ${key}`).not.toBeNull()
      expect(guide!.title.length).toBeGreaterThan(0)
      expect(guide!.sections.length).toBeGreaterThan(0)
      for (const sec of guide!.sections) {
        expect(sec.heading.length).toBeGreaterThan(0)
        expect(sec.lines.length).toBeGreaterThan(0)
        for (const line of sec.lines) {
          expect(line.en.length).toBeGreaterThan(0)
          expect(line.zh.length).toBeGreaterThan(0)
        }
      }
      expect(PANEL_GUIDES[key]).toBe(guide)
    }
  })

  it('基础四派系正面面板覆盖黎明/白天/黄昏三阶段', () => {
    for (const key of ['marquise-front', 'eyrie-front', 'alliance-front', 'vagabond-a-front']) {
      const headings = panelGuide(key)!.sections.map((s) => s.heading).join('|')
      expect(headings).toContain('黎明')
      expect(headings).toContain('白天')
      expect(headings).toContain('黄昏')
    }
  })

  it('未登记的面板 key 返回 null', () => {
    expect(panelGuide('unknown-front')).toBeNull()
  })
})
