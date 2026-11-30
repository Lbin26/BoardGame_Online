import { describe, it, expect } from 'vitest'
import { parse } from 'yaml'
import { loadVocabulary } from '../src/schema/vocabulary'
import { loadTemplates, pickTemplate } from '../src/schema/numberTemplates'
import { validateText } from '../src/schema/load'
import { SimConfigSchema, resolveParamsFromText } from '../src/schema/simConfig'
import { simulateEconomy } from '../src/sim/economy'
import { runSim } from '../src/report'
import { assembleGame } from '../src/assemble'

describe('关键词拼装草案', () => {
  const entries = loadVocabulary()

  it('关键词命中机制且草案通过校验', () => {
    const r = assembleGame(entries, ['背叛', '竞速', '有限信息'], 'betrayRace')
    expect(r.doc.mechanisms).toContain('hidden-roles')
    expect(r.doc.mechanisms).toContain('progress-track')
    expect(r.warnings.some(w => w.includes('数值模板'))).toBe(true)
    expect(validateText(r.text).ok).toBe(true)
    expect(r.doc.subsystems.economy).toBeDefined()
    expect(r.doc.subsystems.scoring).toBeDefined()
    // hidden-roles 命中 hidden-info 模板（第一个有映射的机制）
    expect(r.templateName).toBe('hidden-info')
  })

  it('无命中时回退并给出警告，草案仍合法', () => {
    const r = assembleGame(entries, ['完全无关的说法'], 'remixGame')
    expect(r.warnings.length).toBeGreaterThan(0)
    expect(r.doc.mechanisms).toEqual(['set-collection'])
    expect(validateText(r.text).ok).toBe(true)
  })

  it('非法 key 回退为 remixGame', () => {
    const r = assembleGame(entries, ['合作'], 'Bad-Key')
    expect(r.doc.meta.key).toBe('remixGame')
    expect(r.warnings.some(w => w.includes('camelCase'))).toBe(true)
  })

  it('最多取 3 个机制，阶段与机制一一对应', () => {
    const r = assembleGame(entries, ['背叛', '竞速', '有限信息', '合作', '吹牛', '交易'])
    expect(r.doc.mechanisms.length).toBeLessThanOrEqual(3)
    expect(r.doc.turnStructure.phases.length).toBe(r.doc.mechanisms.length)
  })

  it('withNumbers=false 时子系统为空', () => {
    const r = assembleGame(entries, ['合作'], 'coopDraft', 3, false)
    expect(r.doc.subsystems).toEqual({})
  })

  it('不同关键词选到不同数值模板', () => {
    expect(assembleGame(entries, ['竞速'], 'r1').templateName).toBe('race')
    expect(assembleGame(entries, ['背叛'], 'h1').templateName).toBe('hidden-info')
    expect(assembleGame(entries, ['引擎'], 'e1').templateName).toBe('engine')
    expect(assembleGame(entries, ['战斗'], 'c1').templateName).toBe('conflict')
    expect(assembleGame(entries, ['合作'], 'co1').templateName).toBe('coop')
    expect(assembleGame(entries, ['押注'], 'l1').templateName).toBe('luck')
  })

  it('所有模板都满足护栏且能过校验', () => {
    const book = loadTemplates()
    for (const [name, t] of Object.entries(book.templates)) {
      // 每个 action 必须有净消耗的 cost 资源
      for (const a of t.economy.actions ?? []) {
        const net = Object.entries(a.cost).some(([r, n]) => (a.gain?.[r] ?? 0) < n)
        expect(net, `${name}/${a.key} 自维持`).toBe(true)
      }
      // 每种产出资源都有 sink
      const inflow = new Set((t.economy.perTurn ?? []).filter(p => p.produce > 0).map(p => p.resource))
      for (const r of inflow) {
        const sink = (t.economy.perTurn ?? []).some(p => p.resource === r && p.consume > 0) ||
          (t.economy.actions ?? []).some(a => (a.cost[r] ?? 0) > 0)
        expect(sink, `${name}/${r} noSink`).toBe(true)
      }
      // components 声明覆盖 economy 引用的资源
      const declared = new Set((t.components.resources ?? []).map(r => r.key))
      for (const r of t.economy.resources) expect(declared.has(r), `${name}/${r} 未声明`).toBe(true)
    }
  })

  it('每套模板都有可触发的得分路径（greedy 20 回合 totalVp > 0）', () => {
    const book = loadTemplates()
    for (const [name, t] of Object.entries(book.templates)) {
      const r = simulateEconomy(t.economy, 20, { type: 'greedy' })
      expect(r.totalVp, `${name} 无得分路径`).toBeGreaterThan(0)
      expect(r.stalled, `${name} 卡死`).toBe(false)
    }
  })

  it('模板映射表的 key 都存在于词汇表', () => {
    const keys = new Set(entries.map(e => e.key))
    for (const k of Object.keys(loadTemplates().mechanismMap)) expect(keys.has(k), k).toBe(true)
  })

  it('草案附带可直接运行的模拟配置：模板/路径/参数与草案同源', () => {
    const r = assembleGame(entries, ['背叛', '竞速'], 'betrayRace')
    const config = SimConfigSchema.parse(parse(r.configText))
    expect(config.sim).toBe('economy')
    expect(config.from).toBe('subsystems.economy')
    expect(config.game).toBe('betrayRace.yaml')
    expect(r.configText).toContain('hidden-info')
    expect(r.configText).toContain('非平衡结论')
    const { params, seed, runs } = resolveParamsFromText(r.text, config)
    expect(() => runSim(config.sim, params, seed, runs)).not.toThrow()
  })

  it('每套数值模板生成的配置都能跑通草案', () => {
    for (const [keywords, template] of [
      [['竞速'], 'race'], [['背叛'], 'hidden-info'], [['引擎'], 'engine'],
      [['战斗'], 'conflict'], [['合作'], 'coop'], [['押注'], 'luck'],
      [['完全无关的说法'], 'engine'], // 回退到 set-collection → engine
    ] as [string[], string][]) {
      const r = assembleGame(entries, keywords, 'draftRun')
      expect(r.templateName).toBe(template)
      const config = SimConfigSchema.parse(parse(r.configText))
      const { params, seed, runs } = resolveParamsFromText(r.text, config)
      expect(() => runSim(config.sim, params, seed, runs), `${template} 配置跑不通`).not.toThrow()
    }
  })
})
