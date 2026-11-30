import { describe, expect, it } from 'vitest'
import {
  LIBRARY_ASSETS,
  LIBRARY_CATEGORIES,
  LIBRARY_TOTAL,
} from '@/constants/rootLibrary'

describe('Root 官方素材图鉴', () => {
  it('登记了素材且总数与清单一致', () => {
    expect(LIBRARY_ASSETS.length).toBeGreaterThan(0)
    expect(LIBRARY_TOTAL).toBe(LIBRARY_ASSETS.length)
  })

  it('每条素材都有唯一 id、类别与 WebP 路径', () => {
    const ids = new Set<string>()
    for (const a of LIBRARY_ASSETS) {
      expect(ids.has(a.id)).toBe(false)
      ids.add(a.id)
      expect(a.label.length).toBeGreaterThan(0)
      expect(a.category.length).toBeGreaterThan(0)
      expect(a.categoryLabel.length).toBeGreaterThan(0)
      expect(a.path).toMatch(/^[a-z-]+\/[a-z0-9-]+\.webp$/)
    }
  })

  it('每条素材的类别都在类别清单中', () => {
    const keys = new Set(LIBRARY_CATEGORIES.map((c) => c.key))
    for (const a of LIBRARY_ASSETS) {
      expect(keys.has(a.category)).toBe(true)
    }
  })
})
