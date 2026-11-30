import { describe, it, expect } from 'vitest'
import { loadVocabulary, searchMechanisms } from '../src/schema/vocabulary'

describe('关键词 → 机制检索', () => {
  const entries = loadVocabulary()

  it('每个机制都有非空 experiences', () => {
    for (const e of entries) {
      expect(e.experiences, e.key).toBeDefined()
      expect(e.experiences!.length, e.key).toBeGreaterThan(0)
    }
  })

  it('玩家常用说法能命中预期机制', () => {
    const cases: Array<[string, string]> = [
      ['背叛', 'hidden-roles'],
      ['竞速', 'progress-track'],
      ['有限信息', 'logical-deduction'],
      ['资源紧张', 'economic-management'],
      ['合作', 'cooperation'],
      ['手速', 'reaction'],
      ['吹牛', 'bluffing'],
      ['滚雪球', 'engine-building'],
    ]
    for (const [keyword, expectedKey] of cases) {
      const hits = searchMechanisms(entries, [keyword])
      expect(hits.map(h => h.entry.key), keyword).toContain(expectedKey)
    }
  })

  it('多关键词按命中数排序，未命中返回空', () => {
    const hits = searchMechanisms(entries, ['竞速', '进度'])
    expect(hits[0].entry.key).toBe('progress-track')
    expect(hits[0].matched.length).toBe(2)
    expect(searchMechanisms(entries, ['某个完全无关的说法'])).toEqual([])
  })
})
