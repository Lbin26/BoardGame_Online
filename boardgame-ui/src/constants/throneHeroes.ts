import heroFireMageArt from '@/assets/dice-throne/hero-fire-mage.png'
import heroIronSentinelArt from '@/assets/dice-throne/hero-iron-sentinel.png'
import dieBurnArt from '@/assets/dice-throne/die-burn.png'
import dieFlameArt from '@/assets/dice-throne/die-flame.png'
import dieMeteorArt from '@/assets/dice-throne/die-meteor.png'
import dieRevengeArt from '@/assets/dice-throne/die-revenge.png'
import dieShieldArt from '@/assets/dice-throne/die-shield.png'
import dieSlashArt from '@/assets/dice-throne/die-slash.png'
import dieSoulArt from '@/assets/dice-throne/die-soul.png'
import dieWallArt from '@/assets/dice-throne/die-wall.png'

/** 规则页英雄图鉴用的静态展示数据，与服务端英雄 JSON 定义保持一致。 */
export interface ThroneCodexDiceFace {
  name: string
  values: number[]
  art: string
}

export interface ThroneCodexSkill {
  name: string
  requirement: string
  description: string
  upgraded: string
}

export interface ThroneCodexToken {
  name: string
  description: string
  debuff: boolean
  glyph: string
  art?: string
}

export interface ThroneCodexHero {
  id: string
  name: string
  role: string
  maxHp: number
  description: string
  portrait: string
  color: string
  defense: string
  diceFaces: ThroneCodexDiceFace[]
  skills: ThroneCodexSkill[]
  tokens: ThroneCodexToken[]
}

export const THRONE_HERO_CODEX: ThroneCodexHero[] = [
  {
    id: 'fire-mage',
    name: '火法',
    role: '远程法术爆发',
    maxHp: 50,
    description: '擅长通过火焰法术造成高额伤害，积攒火焰专精强化终局爆发。',
    portrait: heroFireMageArt,
    color: '#d8623a',
    defense: '火焰护盾：投 4 个防御骰，每个火焰造成 1 点不可防御伤害，流星获得 1 层火焰专精。',
    diceFaces: [
      { name: '火焰', values: [1, 2, 3], art: dieFlameArt },
      { name: '燃烧', values: [4], art: dieBurnArt },
      { name: '火魂', values: [5], art: dieSoulArt },
      { name: '流星', values: [6], art: dieMeteorArt },
    ],
    skills: [
      {
        name: '火球术',
        requirement: '火焰×3+',
        description: '造成火焰面数量×2 点伤害，获得 1 层火焰专精。',
        upgraded: '升级后火焰面额外 +1 伤害。',
      },
      {
        name: '燃烧之灵',
        requirement: '火魂×2+',
        description: '对所有对手造成火魂数量点伤害，获得火魂×2 层火焰专精。',
        upgraded: '升级后每个火魂额外 +1 伤害。',
      },
      {
        name: '炎爆术',
        requirement: '火焰×3、流星×1',
        description: '造成 6 点伤害；额外骰：火焰 +3 伤、燃烧施加灼烧、火魂 +2 专精、流星施加倒地。',
        upgraded: '升级后基础伤害 +2。',
      },
      {
        name: '燃烧殆尽',
        requirement: '火焰×1、燃烧×1、火魂×1、流星×1',
        description: '移除最多 4 层火焰专精，每层造成 3 点不可防御伤害，随后获得 1 层专精。',
        upgraded: '无额外升级卡。',
      },
    ],
    tokens: [
      { name: '倒地', description: '进攻投掷前需花费 2 CP 移除，否则跳过进攻投掷。', debuff: true, glyph: '倒', art: dieMeteorArt },
      { name: '灼烧', description: '维持阶段受到 2 点伤害，持续存在。', debuff: true, glyph: '灼', art: dieBurnArt },
      { name: '火焰专精', description: '维持阶段必须移除 1 层，提升火焰类技能效果。', debuff: false, glyph: '焰', art: dieFlameArt },
      { name: '眩晕', description: '不能执行任何行动，攻击结束后移除。', debuff: true, glyph: '晕', art: dieSoulArt },
    ],
  },
  {
    id: 'iron-sentinel',
    name: '铁卫',
    role: '近战坦克 / 控制',
    maxHp: 50,
    description: '擅长防御反击、削弱对手和单体压制，靠破甲、虚弱与铁壁反打。',
    portrait: heroIronSentinelArt,
    color: '#4a79a8',
    defense: '铁壁防御：投 2 个防御骰，每层铁壁额外获得 1 个防御骰。',
    diceFaces: [
      { name: '盾击', values: [1, 2, 3], art: dieShieldArt },
      { name: '重斩', values: [4], art: dieSlashArt },
      { name: '铁壁', values: [5], art: dieWallArt },
      { name: '复仇', values: [6], art: dieRevengeArt },
    ],
    skills: [
      {
        name: '盾牌猛击',
        requirement: '盾击×3+',
        description: '造成盾击面数量点伤害，并施加虚弱（目标伤害减半）。',
        upgraded: '升级后每个盾击面额外 +1 伤害。',
      },
      {
        name: '重斩连击',
        requirement: '重斩×2+',
        description: '每个重斩面造成 3 点伤害；有盾击面时额外施加 1 层破甲。',
        upgraded: '升级后每个重斩面额外 +1 伤害。',
      },
      {
        name: '坚不可摧',
        requirement: '铁壁×3+',
        description: '回复铁壁面×2 点 HP，并获得铁壁面数量的铁壁层。',
        upgraded: '升级后每面额外回复 2 点 HP。',
      },
      {
        name: '复仇反击',
        requirement: '复仇×1',
        description: '造成 4 点伤害并施加嘲讽；若本回合被该目标攻击过则伤害翻倍。',
        upgraded: '无额外升级卡。',
      },
    ],
    tokens: [
      { name: '破甲', description: '受到攻击时每层额外受到 2 点伤害，持续存在。', debuff: true, glyph: '破', art: dieSlashArt },
      { name: '铁壁', description: '防御阶段每层额外获得 1 个防御骰，受攻击结算后移除 1 层。', debuff: false, glyph: '壁', art: dieWallArt },
      { name: '嘲讽', description: '下回合进攻投掷必须选择施加者为目标，回合结束时移除。', debuff: true, glyph: '嘲', art: dieRevengeArt },
      { name: '虚弱', description: '造成的伤害减半（向下取整），回合结束时移除。', debuff: true, glyph: '弱' },
    ],
  },
]
