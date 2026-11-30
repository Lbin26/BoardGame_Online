/** 关键词 → game.yaml 草案（纯模板拼装，无 LLM）。只产出结构合法的初稿，可玩性靠后续迭代。 */
import path from 'node:path'
import { writeFileSync, mkdirSync } from 'node:fs'
import { stringify } from 'yaml'
import type { MechanismEntry } from './schema/vocabulary.js'
import { searchMechanisms } from './schema/vocabulary.js'
import type { GameDoc } from './schema/game.js'
import { loadTemplates, pickTemplate } from './schema/numberTemplates.js'

export interface AssembleResult {
  doc: GameDoc
  text: string
  matched: Array<{ key: string, name: string, via: string[] }>
  warnings: string[]
  templateName: string
  templateLabel: string
  /** 与草案同源的可跑 economy 模拟配置（withNumbers=false 时为空串） */
  configText: string
}

/** 数值模板 → 直接可跑的 sim 配置：草案的子系统即数值单一事实来源，配置仅指定如何跑 */
export function suggestSimConfig(templateName: string, templateLabel: string, gameKey: string): string {
  return [
    `# 标签重组草案的模拟配置：数值模板「${templateLabel}」(${templateName})，仅为起点，非平衡结论`,
    '# game 字段仅标识草案 key；网页工作台取左侧 game.yaml 文本，不读文件',
    `game: ${gameKey}.yaml`,
    'sim: economy',
    'from: subsystems.economy',
    'seed: 42',
    'runs: 10000',
    'overrides:',
    '  turns: 20',
    '  policy:',
    '    type: greedy',
    '',
  ].join('\n')
}

/** 生成两份 economy 模拟配置：static 查 noSink/netFlow，greedy 查 stalled（证据级，报告落盘） */
export function writeSimConfigs(gameOutPath: string): string[] {
  const simsDir = path.join(path.dirname(gameOutPath), 'sims')
  const gameRel = path.relative(simsDir, gameOutPath).replace(/\\/g, '/')
  const configs = [
    { file: 'economy-static.yaml', body: `game: ${gameRel}\nsim: economy\nfrom: subsystems.economy\noverrides:\n  policy: { type: static }\n  turns: 20\nout: economy-static-report.md\n` },
    { file: 'economy-greedy.yaml', body: `game: ${gameRel}\nsim: economy\nfrom: subsystems.economy\noverrides:\n  policy: { type: greedy }\n  turns: 20\nout: economy-greedy-report.md\n` },
  ]
  mkdirSync(simsDir, { recursive: true })
  const written: string[] = []
  for (const c of configs) {
    const p = path.join(simsDir, c.file)
    writeFileSync(p, c.body, 'utf-8')
    written.push(p)
  }
  return written
}

/** 从命中机制取前 maxMechanisms 个拼草案；关键词无命中则回退到 set-collection */
export function assembleGame(entries: MechanismEntry[], keywords: string[], key = 'remixGame', maxMechanisms = 3, withNumbers = true): AssembleResult {
  const hits = searchMechanisms(entries, keywords)
  const warnings: string[] = []
  if (hits.length === 0) {
    warnings.push('关键词无命中，已回退到 set-collection；请换说法或先补体验词标签')
  }
  const picked = hits.length > 0 ? hits.slice(0, maxMechanisms) : entries
    .filter(e => e.key === 'set-collection').map(entry => ({ entry, matched: keywords }))
  const mechanismKeys = picked.map(h => h.entry.key)
  const book = loadTemplates()
  const chosen = pickTemplate(book, mechanismKeys)

  const doc: GameDoc = {
    schemaVersion: 1,
    meta: {
      key: /^[a-z][a-zA-Z0-9]*$/.test(key) ? key : 'remixGame',
      name: keywords.length > 0 ? keywords.join(' + ') + '·重组草案' : '重组草案',
      players: { min: 2, max: 4 },
      durationMin: 30,
      zone: undefined,
    },
    mechanisms: mechanismKeys,
    components: withNumbers ? chosen.template.components : { resources: [{ key: 'token', name: '通用token' }] },
    turnStructure: {
      phases: picked.map((h, i) => ({
        key: `phase${i + 1}`,
        name: h.entry.name,
        summary: `围绕「${h.entry.name}」做一次选择，更新状态后进入下一阶段。命中线索：${h.matched.join('、')}`,
      })),
    },
    subsystems: withNumbers
      ? { economy: chosen.template.economy, scoring: chosen.template.scoring }
      : {},
  }
  if (withNumbers) warnings.push(`数值模板「${chosen.template.label}」(${chosen.name})，仅为起点，非平衡结论`)
  if (key !== doc.meta.key) warnings.push(`key「${key}」非 camelCase，已回退为 ${doc.meta.key}`)
  return {
    doc,
    text: stringify(doc, { lineWidth: 0 }),
    matched: picked.map(h => ({ key: h.entry.key, name: h.entry.name, via: h.matched })),
    warnings,
    templateName: chosen.name,
    templateLabel: chosen.template.label,
    configText: withNumbers ? suggestSimConfig(chosen.name, chosen.template.label, doc.meta.key) : '',
  }
}
