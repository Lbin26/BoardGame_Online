import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { parseMechanismsMd, attachVocabulary } from '../src/mechanisms.js'
import { resolvePaths } from '../src/paths.js'
import { loadVocabulary } from '../../boardgame-design/src/schema/vocabulary.js'

const realMd = () => readFileSync(resolvePaths().mechanismsMdPath, 'utf-8')

describe('parseMechanismsMd（格式由测试钉死）', () => {
  it('真实 md → 42 条，key 集合与词汇表完全相等', () => {
    const list = parseMechanismsMd(realMd())
    expect(list.length).toBe(42)
    expect(new Set(list.map(m => m.key))).toEqual(new Set(loadVocabulary().map(m => m.key)))
  })
  it('首条 simultaneous-action 五要素齐全', () => {
    const first = parseMechanismsMd(realMd())[0]
    expect(first.key).toBe('simultaneous-action')
    expect(first.name).toBe('同时行动')
    expect(first.nameEn).toBe('Simultaneous Action Selection')
    expect(first.zone).toBe('轻策/派对')
    expect(first.elements['说明'].startsWith('所有玩家同时暗选')).toBe(true)
    for (const k of ['说明', '代表作', '设计旋钮', '常见坑', '常见组合'] as const) {
      expect(first.elements[k].length).toBeGreaterThan(0)
    }
  })
  it('缺要素 → throw 点名 key', () => {
    const md = '## 测试区\n### test-mech · 测试 (Test)\n- 说明：x\n- 代表作：y\n- 设计旋钮：z\n- 常见组合：w\n'
    expect(() => parseMechanismsMd(md)).toThrow(/test-mech/)
  })
  it('空文本 → throw', () => {
    expect(() => parseMechanismsMd('')).toThrow()
  })
})

describe('attachVocabulary（体验词/分区从词汇表合并）', () => {
  it('真实数据：42 条均带 experiences/zones/aliases 数组，体验词非空', () => {
    const details = attachVocabulary(parseMechanismsMd(realMd()), loadVocabulary())
    expect(details.length).toBe(42)
    for (const d of details) {
      expect(Array.isArray(d.experiences), d.key).toBe(true)
      expect(Array.isArray(d.zones), d.key).toBe(true)
      expect(Array.isArray(d.aliases), d.key).toBe(true)
      expect(d.experiences!.length, d.key).toBeGreaterThan(0)
    }
  })
  it('按 key 对齐：engine-building 带「滚雪球」，hidden-roles 带「背叛」', () => {
    const details = attachVocabulary(parseMechanismsMd(realMd()), loadVocabulary())
    expect(details.find(d => d.key === 'engine-building')!.experiences).toContain('滚雪球')
    expect(details.find(d => d.key === 'hidden-roles')!.experiences).toContain('背叛')
    expect(details.find(d => d.key === 'engine-building')!.zones).toContain('strategy')
  })
  it('词汇表缺 key → 三项退化为数组，不丢五要素', () => {
    const one = parseMechanismsMd(realMd())[0]
    const [merged] = attachVocabulary([one], [])
    expect(merged.experiences).toEqual([])
    expect(merged.zones).toEqual([])
    expect(merged.elements).toEqual(one.elements)
  })
})