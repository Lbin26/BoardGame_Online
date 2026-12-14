/** 工作台预置：sampleKey 对应样本 meta.key；demo=true 的预置为演示数据，非样本数值 */
export interface Preset {
  key: string
  label: string
  sampleKey: string
  configText: string
  demo: boolean
}

const DEMO_HEADER = '# 演示数据，非样本数值（本样本无可模拟子系统，overrides 注入演示骰子参数）\n'

function demoConfig(file: string): string {
  return (
    DEMO_HEADER +
    `game: ${file}\nsim: dice\nfrom: subsystems.scoring\nseed: 42\nruns: 10000\n` +
    "overrides:\n  count: 2\n  faces: [1, 2, 3, 4, 5, 6]\n  symbol: 6\n  op: '>='\n  value: 10\n"
  )
}

export const PRESETS: Preset[] = [
  {
    key: 'splendor',
    label: '璀璨宝石 · 经济',
    sampleKey: 'splendor',
    demo: false,
    configText: 'game: splendor.yaml\nsim: economy\nfrom: subsystems.economy\nseed: 42\nruns: 1000\noverrides:\n  turns: 20\n',
  },
  {
    key: 'brass',
    label: '伯明翰 · 经济',
    sampleKey: 'brass',
    demo: false,
    configText: 'game: brass.yaml\nsim: economy\nfrom: subsystems.economy\nseed: 42\nruns: 1000\noverrides:\n  turns: 20\n',
  },
  {
    key: 'diceThrone',
    label: '王权骰铸 · 战斗',
    sampleKey: 'diceThrone',
    demo: false,
    configText: 'game: diceThrone.yaml\nsim: conflict\nfrom: subsystems.conflict\nseed: 42\nruns: 10000\n',
  },
  {
    key: 'splendorScoring',
    label: '璀璨宝石 · 计分（演示数值）',
    sampleKey: 'splendor',
    demo: true,
    configText:
      '# 演示数值，非样本平衡证据；真实项目的 value/probability 写进 game.yaml 的 vpSources\n' +
      'game: splendor.yaml\nsim: scoring\nfrom: subsystems.scoring\nseed: 42\nruns: 10000\n' +
      'overrides:\n  players: 4\n  sources:\n' +
      '    - { key: gems, name: 宝石组合, value: 3, probability: 0.55 }\n' +
      '    - { key: noble, name: 贵族, value: 5, probability: 0.25 }\n' +
      '    - { key: cards, name: 卡牌分, value: 1, probability: 0.7 }\n',
  },
  {
    key: 'hanabiHand',
    label: '花火 · 手牌（演示数值）',
    sampleKey: 'hanabi',
    demo: true,
    configText:
      '# 演示数值，非样本平衡证据；真实项目的牌库写进 game.yaml 的 subsystems.hand\n' +
      'game: hanabi.yaml\nsim: hand\nfrom: subsystems.scoring\nseed: 42\nruns: 10000\n' +
      'overrides:\n  handSize: 4\n' +
      '  deck:\n    - { key: red, count: 10 }\n    - { key: blue, count: 10 }\n    - { key: hint, count: 5 }\n' +
      '  targets:\n    - { key: pairRed, name: 双红, cards: [{ key: red, count: 2 }] }\n' +
      '    - { key: tripleBlue, name: 三蓝, cards: [{ key: blue, count: 3 }] }\n',
  },
  { key: 'xiangqi', label: '中国象棋 · 演示骰子', sampleKey: 'xiangqi', demo: true, configText: demoConfig('xiangqi.yaml') },
  { key: 'go', label: '围棋 · 演示骰子', sampleKey: 'go', demo: true, configText: demoConfig('go.yaml') },
  { key: 'gomoku', label: '五子棋 · 演示骰子', sampleKey: 'gomoku', demo: true, configText: demoConfig('gomoku.yaml') },
  { key: 'avalon', label: '阿瓦隆 · 演示骰子', sampleKey: 'avalon', demo: true, configText: demoConfig('avalon.yaml') },
]