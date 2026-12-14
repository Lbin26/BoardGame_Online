/** 机制库五要素解析：唯一权威是 references/mechanisms.md（规整格式由测试钉死） */
import type { MechanismEntry } from '../../boardgame-design/src/schema/vocabulary.js'

export interface MechanismDetail {
  key: string
  name: string
  nameEn: string
  zone: string
  elements: { '说明': string; '代表作': string; '设计旋钮': string; '常见坑': string; '常见组合': string }
  /** 玩家常用说法（体验词），来自词汇表 data/mechanisms.yaml，供「体验词检索」 */
  experiences?: string[]
  /** 英文分区 key（可多区），来自词汇表，供样本/机制按分区筛选 */
  zones?: string[]
  /** 别名（中文标签），来自词汇表 */
  aliases?: string[]
}

/**
 * 把词汇表里的 experiences/zones/aliases 合并到五要素档案。
 * 五要素仍以 mechanisms.md 为权威，体验词/分区以 mechanisms.yaml 为权威（单一事实来源）。
 * 按 key 对齐；词汇表缺项时退回空数组，保证前端检索字段恒为数组。
 */
export function attachVocabulary(details: MechanismDetail[], entries: MechanismEntry[]): MechanismDetail[] {
  const byKey = new Map(entries.map(e => [e.key, e]))
  return details.map(d => {
    const e = byKey.get(d.key)
    return {
      ...d,
      experiences: e?.experiences ?? [],
      zones: e?.zones ?? [],
      aliases: e?.aliases ?? [],
    }
  })
}

const ELEMENT_KEYS = ['说明', '代表作', '设计旋钮', '常见坑', '常见组合'] as const
type ElementKey = typeof ELEMENT_KEYS[number]

export function parseMechanismsMd(text: string): MechanismDetail[] {
  const out: MechanismDetail[] = []
  let zone = ''
  let cur: MechanismDetail | undefined
  for (const line of text.split(/\r?\n/)) {
    const h3 = /^### ([a-z0-9-]+) · (.+?) \((.+)\)\s*$/.exec(line)
    if (h3) {
      cur = {
        key: h3[1], name: h3[2], nameEn: h3[3], zone,
        elements: { '说明': '', '代表作': '', '设计旋钮': '', '常见坑': '', '常见组合': '' },
      }
      out.push(cur)
      continue
    }
    const h2 = /^## (?!#)(.+)$/.exec(line)
    if (h2) { zone = h2[1].trim(); continue }
    const el = /^- (说明|代表作|设计旋钮|常见坑|常见组合)：(.*)$/.exec(line)
    if (el && cur) cur.elements[el[1] as ElementKey] = el[2].trim()
  }
  if (out.length === 0) throw new Error('机制库为空或格式不符（须为 ### key · 中文名 (English)）')
  for (const m of out) {
    const missing = ELEMENT_KEYS.filter(k => !m.elements[k])
    if (missing.length > 0) throw new Error(`机制 ${m.key} 缺少要素: ${missing.join(', ')}`)
  }
  return out
}