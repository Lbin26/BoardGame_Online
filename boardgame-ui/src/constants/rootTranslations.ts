/**
 * 茂林源记（Root）素材中文翻译表。
 *
 * 素材为英文原版 WebP 位图，图片内文字无法直接改写，故以「原文 → 译文」对照的方式
 * 在图鉴页展示：面板按栏目逐条翻译，卡牌给中文卡名与效果。
 *
 * 数据核对来源：用户提供的《角色面板》PDF 正面 6 派系 + 通用背面结构，
 * 以及 LederCards/cards 的 rootbasegame 卡名（content/card-data/root/en-US）。
 */

/* ------------------------------------------------------------------ *
 * 一、角色面板（16 页）栏目级翻译
 * ------------------------------------------------------------------ */

export interface TranslatedLine {
  en: string
  zh: string
}

export interface PanelSection {
  /** 中文栏目标题，如「黎明」「制作卡」 */
  heading: string
  lines: TranslatedLine[]
}

export interface PanelGuide {
  /** 派系中文名 */
  title: string
  /** 一句话定位 */
  tagline: string
  /** 顶部特性条原文 → 译文 */
  traits: TranslatedLine[]
  /** 分栏目对照 */
  sections: PanelSection[]
  /** 补充说明 */
  note?: string
}

/** 通用背面（setup / 配件清单）栏目 */
const BACK_SECTIONS: PanelSection[] = [
  {
    heading: '配件清单',
    lines: [
      { en: 'Components', zh: '配件：本派系专属棋子、建筑、标记与卡牌' },
      { en: 'Warriors', zh: '士兵' },
      { en: 'Buildings / Tokens', zh: '建筑 / 标记' },
      { en: 'Crafted Items', zh: '制作物品槽（流浪者可将卡牌交给此派系换取物品）' },
    ],
  },
  {
    heading: '难度与开局',
    lines: [
      { en: 'Difficulty', zh: '难度评级（供选派系时参考）' },
      { en: 'Setup', zh: '开局布置：按编号顺序在本派系起始清空地放置棋子' },
      { en: 'Place your score marker at 0', zh: '把计分标记放到计分轨的 0 格' },
      { en: 'Take 3 cards', zh: '从牌库抽取 3 张起始手牌' },
    ],
  },
]

const back = (title: string): PanelGuide => ({
  title,
  tagline: '背面：配件清单、难度评价与开局布置说明。',
  traits: [],
  sections: BACK_SECTIONS,
  note: '背面用于开局摆放棋子，其数值与正面计分轨一一对应。',
})

export const PANEL_GUIDES: Record<string, PanelGuide> = {
  'marquise-front': {
    title: '猫侯爵',
    tagline: '你已征服森林。现在必须建立一座配得上你名号的王国。',
    traits: [
      { en: 'The Keep', zh: '要塞：只能在放有要塞标记的清空地放置己方棋子。' },
      { en: 'Field Hospitals', zh: '野战医院：己方士兵被移除时，可支付同清空地花色的卡牌，将士兵放回要塞。' },
      { en: 'Crafted Items', zh: '制作物品：流浪者可给你卡牌，让你取走这些物品。' },
    ],
    sections: [
      {
        heading: '黎明',
        lines: [
          { en: 'Birdsong — Place one wood at each sawmill.', zh: '黎明：在每座锯木场各放 1 点木材。' },
        ],
      },
      {
        heading: '白天',
        lines: [
          { en: '1st Craft using workshops.', zh: '第 1 行动：用「工坊」制作卡牌。' },
          { en: '2nd Take up to 3 actions, plus one per wood you spend.', zh: '第 2 行动：最多执行 3 个行动，每消耗 1 点木材额外 +1 行动。' },
          { en: 'Battle', zh: '战斗：向敌方清空地发起攻击。' },
          { en: 'March — Take two moves.', zh: '行军：移动两步。' },
          { en: 'Recruit — Once per turn, place one warrior at each recruiter.', zh: '征兵：每回合一次，在每个征兵处各放 1 名士兵。' },
          { en: 'Build — In a clearing you rule, place a building, spending its cost in wood.', zh: '建造：在己方统治的清空地，支付对应木材建造建筑。' },
          { en: 'Overwork — Spend a card to place one wood at a sawmill in a matching clearing.', zh: '加班：弃一张牌，在匹配花色的锯木场放 1 点木材。' },
        ],
      },
      {
        heading: '黄昏',
        lines: [
          { en: 'Evening — Draw 1 card, plus 1 card per wood showing. Discard down to 5 cards.', zh: '黄昏：抽 1 张牌，每展示 1 点木材额外抽 1 张，然后弃牌至 5 张。' },
        ],
      },
      {
        heading: '建筑计分表',
        lines: [
          { en: 'Buildings: Sawmills / Workshops / Recruiters', zh: '建筑：锯木场 / 工坊 / 征兵处' },
          { en: 'Cost 0–4 wood; VP +1 to +5 per same-type building', zh: '造价 0–4 木材；同类建筑越多，建造得分越高（+1 至 +5 VP）' },
        ],
      },
    ],
  },
  'marquise-back': back('猫侯爵'),

  'eyrie-front': {
    title: '鹰王朝',
    tagline: '猫侯爵衰弱的瞬间，我们集结了部族，要为夺回与生俱来的权利而战。',
    traits: [
      { en: 'Lords of the Forest — You rule any clearings where you are tied in presence.', zh: '森林之主：势均力敌（并列最多）时，你仍统治该清空地。' },
      { en: 'Disdain for Trade — When crafting items, you score only 1 VP.', zh: '不屑贸易：制作物品时只得 1 VP。' },
      { en: 'Crafted Items', zh: '制作物品：流浪者可给你卡牌，让你取走这些物品。' },
    ],
    sections: [
      {
        heading: '顶部行动轨',
        lines: [
          { en: 'Recruit …in a matching clearing with a roost.', zh: '征兵：在有巢穴且花色匹配的清空地补充士兵。' },
          { en: 'Move …from a matching clearing.', zh: '移动：从花色匹配的清空地出发。' },
          { en: 'Battle …in a matching clearing.', zh: '战斗：在花色匹配的清空地作战。' },
          { en: 'Build …in a matching clearing you rule without a roost.', zh: '建造：在己方统治、无巢穴且花色匹配的清空地建巢。' },
          { en: 'The Decree', zh: '法令：白天须从左到右完成法令上每张牌对应的行动。' },
        ],
      },
      {
        heading: '黎明',
        lines: [
          { en: '1st If your hand is empty, draw 1 card.', zh: '第 1：手牌为空时抽 1 张牌。' },
          { en: '2nd Add one or two cards to the Decree.', zh: '第 2：往法令添加 1–2 张牌（仅一张牌可为鸟牌）。' },
          { en: '3rd If you have no roosts, place a roost and 3 warriors in the clearing with the fewest warriors.', zh: '第 3：若无巢穴，在士兵最少的清空地放 1 巢穴 + 3 士兵。' },
        ],
      },
      {
        heading: '白天',
        lines: [
          { en: '1st Craft using roosts.', zh: '第 1：用「巢穴」制作卡牌。' },
          { en: '2nd Resolve the Decree from left column to right, taking one action per card in a matching clearing.', zh: '第 2：从左到右结算法令，每张牌在其匹配花色的清空地执行一个行动。' },
        ],
      },
      {
        heading: '黄昏',
        lines: [
          { en: 'Evening — Score 1 VP of rightmost empty space on the Roosts track.', zh: '黄昏：按「巢穴」轨上最右侧空格计分。' },
          { en: 'Draw 1 card, plus 1 card per wood showing. Discard down to 5 cards.', zh: '抽 1 张牌，每展示 1 点木材额外抽 1 张，弃牌至 5 张。' },
        ],
      },
      {
        heading: '动荡（Turmoil）',
        lines: [
          { en: 'If you cannot take an action in the Decree…', zh: '若无法完成法令上的行动，依次执行：' },
          { en: '1st Humiliate: Lose one VP per bird card (including Viscer).', zh: '第 1 羞辱：每张鸟牌（含造物）失去 1 VP。' },
          { en: '2nd Purge: Discard Decree, except Viscer.', zh: '第 2 肃清：弃掉法令，保留造物。' },
          { en: '3rd Depose: Flip leader face down and choose a new one.', zh: '第 3 废黜：翻面领袖并选新领袖，重置造物。' },
          { en: '4th Rest: Immediately end Daylight and go to Evening.', zh: '第 4 休整：立即结束白天进入黄昏。' },
        ],
      },
      { heading: '其他', lines: [{ en: 'Roosts / Leader Card', zh: '巢穴轨 / 领袖卡位' }] },
    ],
  },
  'eyrie-back': back('鹰王朝'),

  'alliance-front': {
    title: '林地联盟',
    tagline: '当有人移除同情标记或派兵进入同情清空地，用手牌中匹配花色的牌加入民意并抽牌。',
    traits: [
      { en: 'Outrage', zh: '义愤：有人移除同情或进军同情清空地时，可弃匹配花色手牌加入民意并抽牌。' },
      { en: 'Guerrilla War — In battle as defender, you use the higher roll and the attacker uses the lower.', zh: '游击战：作为防守方时你用较高的骰点、进攻方用较低骰点。' },
      { en: 'Crafted Items', zh: '制作物品：流浪者可给你卡牌，让你取走这些物品。' },
    ],
    sections: [
      {
        heading: '黎明',
        lines: [
          { en: '1st Revolt (any number of times): Remove all enemy pieces in a sympathetic clearing; place matching pieces and warriors.', zh: '第 1 起义（任意次）：清除某同情清空地的敌方棋子，放入等量匹配同情的民意与士兵可得 VP。' },
          { en: '2nd Spread Sympathy (any number of times): Spend supporters per Sympathy track to place sympathy in a clearing.', zh: '第 2 传播同情（任意次）：按同情轨花费民意，在清空地放置同情标记。' },
        ],
      },
      {
        heading: '白天',
        lines: [
          { en: 'You may take any number of actions.', zh: '白天可执行任意数量的行动。' },
          { en: 'Craft using sympathy.', zh: '制作：用「同情标记」制作卡牌。' },
          { en: 'Mobilize — Add a card from hand to your Supporters stack.', zh: '动员：把手牌 1 张加入民意堆。' },
          { en: 'Train — Spend a card matching a built base to place a warrior in the Officers box.', zh: '训练：弃一张与已建基地匹配的牌，在军官区放 1 名士兵。' },
        ],
      },
      {
        heading: '黄昏',
        lines: [
          { en: '1st Military Operations up to officers: Move / Battle / Recruit / Organize.', zh: '第 1 军事行动（数量上限同军官数）：移动 / 战斗 / 征兵（在基地放兵）/ 整编（移除士兵并放同情）。' },
          { en: '2nd Draw 1 card, plus 1 per matching suit showing. Discard down to 5 cards.', zh: '第 2 抽 1 张牌，每展示 1 个匹配花色额外抽 1 张，弃牌至 5 张。' },
        ],
      },
      {
        heading: '区域说明',
        lines: [
          { en: 'Supporters', zh: '民意：若无基地，可弃掉任何可加入的牌。' },
          { en: 'Bases / Officers', zh: '基地轨 / 军官区' },
          { en: 'Removing Bases: discard matching supporters and half of officers (rounded up).', zh: '移除基地：弃掉对应民意并移除一半军官（向上取整）。' },
          { en: 'Sympathy — Placement Limits / Martial Law', zh: '同情轨：每处清空地只能有 1 个标记；目标清空地有至少 3 名他方士兵须额外花费 1 张民意牌（戒严）。' },
        ],
      },
    ],
  },
  'alliance-back': back('林地联盟'),

  'vagabond-a-front': {
    title: '流浪者 · 甲',
    tagline: '你在林间游荡，只求在这正在成形的新社会里谋得一席之地。',
    traits: [
      { en: 'Nimble — You can move regardless of who rules your clearing.', zh: '敏捷：无论谁统治，你都能从所在清空地移动。' },
      { en: 'Lone Wanderer — Your pawn is not a warrior; if an effect removes all enemy pieces from your clearing, you damage three items.', zh: '独行侠：你的棋子不是士兵；若效果从你的清空地移除全部敌方棋子，你损坏 3 件物品。' },
      { en: 'Relationships / Satchel / Character Card', zh: '关系轨 / 背包 / 角色卡' },
    ],
    sections: [
      {
        heading: '黎明',
        lines: [
          { en: '1st Refresh 3 items, plus 2 per tea.', zh: '第 1 修复 3 件物品，每点茶额外 +2。' },
          { en: '2nd Slip — May move to a clearing or forest at no cost.', zh: '第 2 溜走：可免费移动到清空地或森林。' },
        ],
      },
      {
        heading: '白天',
        lines: [
          { en: 'Move — may move into forest.', zh: '移动：可进入森林。' },
          { en: 'Battle — max one item undamaged per remaining–damaged record.', zh: '战斗：每件未损坏物品可参与一次攻击。' },
          { en: 'Explore — Take item from ruin in your clearing. Score VP.', zh: '探索：从所在清空地的遗迹取 1 件物品并计分。' },
          { en: 'Aid — Give a card matching your clearing to a player; take an item from them.', zh: '援助：给所在清空地花色匹配的牌，从对方取 1 件物品。' },
          { en: 'Quest — Claim a quest and replace it.', zh: '任务：领取一张任务牌并补一张。' },
          { en: 'Strike — Remove a piece in your clearing, warriors first.', zh: '突袭：移除所在清空地 1 枚棋子，优先士兵。' },
          { en: 'Repair or Craft — when craft, all hammers match your clearing.', zh: '修理或制作：制作时所有锤子都匹配你所在清空地花色。' },
        ],
      },
      {
        heading: '黄昏',
        lines: [
          { en: "1st An Evening's Rest — If in forest, repair all items.", zh: '第 1 夜晚休整：若在森林，修复全部物品。' },
          { en: '2nd Draw 1 card, plus 1 per coin stack.', zh: '第 2 抽 1 张牌，每堆硬币额外抽 1 张。' },
          { en: '3rd Discard down to 5 cards.', zh: '第 3 弃牌至 5 张。' },
          { en: '4th Remove items in Satchel down to 6, plus 2 per bag.', zh: '第 4 弃背包物品至 6 件，每个袋子额外 +2。' },
        ],
      },
      {
        heading: '区域说明',
        lines: [
          { en: 'Relationships: Hostile / Indifferent / Allied', zh: '关系轨：敌对 / 冷漠 / 结盟（结盟后可与盟友士兵一同作战并计分）' },
          { en: 'Satchel / Damaged — Cannot be used until repaired.', zh: '背包 / 损坏区：损坏物品须修复后才能使用。' },
        ],
      },
    ],
  },
  'vagabond-a-back': back('流浪者 · 甲'),
  'vagabond-b-front': {
    title: '流浪者 · 乙',
    tagline: '另一版流浪者面板：起始物品与关系轨排布略有差异，机制与「甲」一致。',
    traits: [
      { en: 'Nimble / Lone Wanderer', zh: '敏捷 / 独行侠（同流浪者·甲）' },
    ],
    sections: [
      {
        heading: '三阶段与行动',
        lines: [
          { en: 'Birdsong / Daylight / Evening', zh: '黎明 / 白天 / 黄昏：行动顺序与流浪者·甲相同' },
          { en: 'Explore / Aid / Quest / Strike / Repair or Craft', zh: '探索 / 援助 / 任务 / 突袭 / 修理或制作' },
        ],
      },
    ],
    note: '与「甲」的差异仅在起始物品和任务区排布，请以图片实际标注为准。',
  },
  'vagabond-b-back': back('流浪者 · 乙'),

  'riverfolk-front': {
    title: '河岸商会',
    tagline: '河岸商会永远在寻找新市场——毕竟，哪里有淤泥，哪里就有蛤蜊。',
    traits: [
      { en: 'For Sale — You have a public hand.', zh: '待售：你的手牌公开，其他玩家可购买。' },
      { en: 'Swimmers — You treat rivers as paths and may move along rivers regardless of ruler.', zh: '游泳者：河流视为道路，可沿河移动且不受统治者限制。' },
      { en: 'Crafted Items', zh: '制作物品：流浪者可给你卡牌，让你取走这些物品。' },
    ],
    sections: [
      {
        heading: '黎明',
        lines: [
          { en: '1st Protectionism — If Payments is empty, place two warriors in it.', zh: '第 1 保护主义：若「报酬」区为空，在其中放 2 名士兵。' },
          { en: '2nd Score Dividends — If any trade posts are on the map, score 1 VP per two funds.', zh: '第 2 分红：地图上有贸易站时，每 2 点资金得 1 VP。' },
          { en: '3rd Gather Funds — Move all warriors on faction board to the Funds box.', zh: '第 3 筹集资金：把面板上的士兵全部移入「资金」区。' },
        ],
      },
      {
        heading: '白天',
        lines: [
          { en: 'Move — Commit a fund to move.', zh: '移动：投入 1 点资金移动。' },
          { en: 'Battle — Commit a fund to battle.', zh: '战斗：投入 1 点资金战斗。' },
          { en: 'Craft — Commit funds to empty spaces on Trade Posts tracks to craft.', zh: '制作：把资金投入到贸易站轨的空格来制作卡牌（可改为在报酬区放兵）。' },
          { en: 'Draw — Commit a fund to draw a card.', zh: '抽牌：投入 1 点资金抽 1 张牌。' },
          { en: 'Recruit — Spend a fund to place a warrior in any clearing with a river.', zh: '征兵：花 1 点资金在临河清空地放 1 名士兵。' },
          { en: 'Establish a Trade Post with Garrison — Spend funds to place a matching trade post and a warrior.', zh: '设立驻军贸易站：花费资金放置匹配花色的贸易站与士兵。' },
        ],
      },
      {
        heading: '黄昏',
        lines: [
          { en: '1st Discard down to 5 cards.', zh: '第 1 弃牌至 5 张。' },
          { en: '2nd Set Service Costs.', zh: '第 2 设定手牌 / 河船 / 佣兵的服务价格。' },
        ],
      },
      {
        heading: '区域说明',
        lines: [
          { en: 'Payments / Funds / Commitments', zh: '报酬区 / 资金区 / 承诺区' },
          { en: 'Services — hand cards, riverboats, mercenaries', zh: '服务：手牌、河船、佣兵（其他玩家黎明时可购买）' },
          { en: 'Trade Posts — half of funds removed when a post is removed from the map', zh: '贸易站轨：贸易站被移除时，移除一半资金（向上取整）' },
        ],
      },
    ],
  },
  'riverfolk-back': back('河岸商会'),

  'lizard-front': {
    title: '蜥蜴教团',
    tagline: '被移除的防守士兵会变成侍僧；鸟牌不能用于你的仪式。',
    traits: [
      { en: 'Revenge — Your removed defending warriors become acolytes.', zh: '复仇：你被移除的防守士兵变为侍僧。' },
      { en: 'Hatred of Birds — Bird cards are not wild for your rituals.', zh: '憎恨鸟类：鸟牌不能作为你仪式的万能牌。' },
      { en: 'Pilgrims — You rule any clearings where you have any gardens.', zh: '朝圣者：有花园的清空地均由你统治。' },
    ],
    sections: [
      {
        heading: '黎明',
        lines: [
          { en: '1st Adjust the Outcast.', zh: '第 1 调整弃民。' },
          { en: '2nd Discard Lost Souls.', zh: '第 2 丢弃迷失之魂。' },
          { en: '3rd Perform Conspiracies in Outcast clearings.', zh: '第 3 在弃民花色的清空地执行阴谋。' },
        ],
      },
      {
        heading: '白天',
        lines: [
          { en: 'Reveal any number of cards from your hand, and perform one ritual for each.', zh: '从手牌展示任意数量的牌，每张执行一种仪式。' },
          { en: 'Build — Place a garden in a matching clearing you rule.', zh: '建造：在己方统治且匹配的清空地建花园。' },
          { en: 'Recruit — Place a warrior in a matching clearing.', zh: '征兵：在匹配花色的清空地放 1 名士兵。' },
          { en: 'Score — once per suit per turn: discard matching cards, score for empty Gardens space.', zh: '计分：每花色每回合一次，弃匹配牌并按花园空位计分。' },
          { en: 'Sacrifice — Place one warrior in the Acolytes box.', zh: '献祭：在侍僧区放 1 名士兵。' },
        ],
      },
      {
        heading: '黄昏',
        lines: [
          { en: '1st Return revealed cards to hand.', zh: '第 1 把展示的牌收回手牌。' },
          { en: '2nd Craft using gardens matching Outcast suit.', zh: '第 2 用匹配弃民花色的花园制作卡牌。' },
          { en: '3rd Draw 1 card, plus 1 per matching suit showing. Discard down to 5 cards.', zh: '第 3 抽 1 张牌，每展示 1 个匹配花色额外抽 1 张，弃牌至 5 张。' },
        ],
      },
      {
        heading: '区域说明',
        lines: [
          { en: 'Conspiracies: Crusade / Sanctify', zh: '阴谋：十字军（弃侍僧移除敌方棋子并建花园）/  Sanctify 祝圣（弃侍僧移除敌方建筑并建花园）' },
          { en: 'The Outcast / Lost Souls / Gardens', zh: '弃民轨 / 迷失之魂区 / 花园计分表' },
        ],
      },
    ],
  },
  'lizard-back': back('蜥蜴教团'),

  'mechanical-a-front': {
    title: '机械侯爵 · 甲',
    tagline: '自动机对手：按命令卡序列行动，无需真人玩家。',
    traits: [{ en: 'Mechanical Marquise', zh: '机械侯爵：按命令卡序列自动行动。' }],
    sections: [
      { heading: '行动', lines: [{ en: 'Birdsong / Daylight / Evening', zh: '黎明 / 白天 / 黄昏：按命令卡指示执行行动。' }] },
    ],
    note: '该页为自动机面板，细节请以图片标注为准。',
  },
  'mechanical-b-front': {
    title: '机械侯爵 · 乙',
    tagline: '机械侯爵的另一种版式，含合作模式补充说明。',
    traits: [{ en: 'Mechanical Marquise', zh: '机械侯爵：按命令卡序列自动行动。' }],
    sections: [
      { heading: '行动', lines: [{ en: 'Co-op rules', zh: '合作模式：多名玩家共同指挥机械侯爵。' }] },
    ],
    note: '该页为自动机面板，细节请以图片标注为准。',
  },
}

/** 取某面板的中文译文；未登记则返回 null（页面回退到原有 note） */
export function panelGuide(key: string): PanelGuide | null {
  return PANEL_GUIDES[key] ?? null
}

/* ------------------------------------------------------------------ *
 * 二、卡牌中文名与效果
 * ------------------------------------------------------------------ */

export interface CardTranslation {
  name: string
  text: string
  /** 'dominance' 支配 | 'ambush' 伏击 | 'craft' 制作 | 'ext' 扩展/教程 */
  kind: 'dominance' | 'ambush' | 'craft' | 'ext'
  /** 制作所需同花色工坊数（鹰为巢穴、联盟为同情、流浪者为对应锤子），仅制作卡登记 */
  workshopCost?: number
}

/** 花色的中文名 */
export const SUIT_ZH: Record<string, string> = {
  bird: '鸟（万能）',
  bunny: '兔',
  rabbit: '兔',
  fox: '狐',
  mouse: '鼠',
}

const DOMINANCE_TEXT =
  '至少 10 VP 时可在白天激活并移走计分标记；之后于黎明达成控制条件即获胜（狐/兔/鼠：控制 3 处同花色清空地；鸟：控制两处对角清空地）。'
const AMBUSH_TEXT =
  '战斗开始时防守方可打出，立即造成 2 点伤害；攻击方可打出同花色伏击牌取消之。'

/** 全部卡牌中文翻译（key 为 rootLibrary 的 asset id） */
export const CARD_TRANSLATIONS: Record<string, CardTranslation> = {
  'card-dominancebird': { name: '支配（鸟）', text: DOMINANCE_TEXT, kind: 'dominance' },
  'card-dominancebunny': { name: '支配（兔）', text: DOMINANCE_TEXT, kind: 'dominance' },
  'card-dominancefox': { name: '支配（狐）', text: DOMINANCE_TEXT, kind: 'dominance' },
  'card-dominancemouse': { name: '支配（鼠）', text: DOMINANCE_TEXT, kind: 'dominance' },
  'card-ambushbird': { name: '伏击！（鸟）', text: AMBUSH_TEXT, kind: 'ambush' },
  'card-ambushbunny': { name: '伏击！（兔）', text: AMBUSH_TEXT, kind: 'ambush' },
  'card-ambushfox': { name: '伏击！（狐）', text: AMBUSH_TEXT, kind: 'ambush' },
  'card-ambushmouse': { name: '伏击！（鼠）', text: AMBUSH_TEXT, kind: 'ambush' },
  'card-advocates': { name: '辩护人', text: '制作后，本回合你在战斗中掷骰可取高值。', kind: 'craft' },
  'card-anvil': { name: '铁砧', text: '制作后获得「铁砧」物品，流浪者可用它修复损坏物品。', kind: 'craft' },
  'card-apprentice': { name: '学徒', text: '制作后，本回合可额外制作一张牌。', kind: 'craft' },
  'card-armorers': { name: '甲匠', text: '战斗中可弃置此牌，忽略本场战斗中掷骰造成的全部伤害。', kind: 'craft' },
  'card-armstrader': { name: '军火商', text: '制作后获得「剑」物品。', kind: 'craft' },
  'card-bakesale': { name: '烘焙义卖', text: '制作后获得 3 声望，然后弃置此牌。', kind: 'craft', workshopCost: 2 },
  'card-betterburrowbank': { name: '改良洞穴银行', text: '制作后，每展示 1 枚硬币额外抽 1 张牌（流浪者适用）。', kind: 'craft' },
  'card-birdybindle': { name: '鸟形行囊', text: '制作后获得「背包」物品。', kind: 'craft' },
  'card-boatbuilders': { name: '造船匠', text: '制作后获得「河船」物品。', kind: 'craft' },
  'card-boldleadership': { name: '果敢领导', text: '制作后，本回合每个征兵处可额外放 1 名士兵（猫侯爵适用）。', kind: 'craft' },
  'card-brutaltactics': { name: '残暴战术', text: '战斗造成伤害后，可再移除 1 枚敌方建筑或标记。', kind: 'craft' },
  'card-brazendemagogue': { name: '厚颜煽动者', text: '制作后，本回合每个征兵处额外放 1 名士兵（猫侯爵适用）。', kind: 'craft' },
  'card-corvidplanners': { name: '乌鸦策划者', text: '制作后可查看一名玩家的手牌并放置咒符（乌鸦适用）。', kind: 'craft' },
  'card-charmoffensive': { name: '魅力攻势', text: '制作后改善与一名玩家的关系（流浪者适用）。', kind: 'craft' },
  'card-cobbler': { name: '鞋匠', text: '制作后获得「靴子」物品。', kind: 'craft' },
  'card-codebreakers': { name: '破译专家', text: '制作后，可查看一名玩家的手牌（乌鸦适用）。', kind: 'craft' },
  'card-coffinmakers': { name: '棺材匠', text: '制作后获得「铁锹」物品。', kind: 'craft' },
  'card-commandwarren': { name: '指挥兔穴', text: '制作后，本回合额外执行一个行动（兔族适用）。', kind: 'craft' },
  'card-companions': { name: '同伴', text: '制作后，与一名玩家的关系直接提升（流浪者适用）。', kind: 'craft' },
  'card-crossbowbird': { name: '弩（鸟）', text: '制作后获得「弩」物品，可在战斗中使用。', kind: 'craft' },
  'card-crossbowmouse': { name: '弩（鼠）', text: '制作后获得「弩」物品，可在战斗中使用。', kind: 'craft' },
  'card-eyrieemigre': { name: '鹰王朝移民', text: '扩展牌：把此牌加入法令或用于鹰王朝专属效果。', kind: 'ext' },
  'card-falseorders': { name: '假命令', text: '战斗前打出，令对方一枚棋子移动。', kind: 'craft' },
  'card-favorofthefoxes': { name: '狐之眷顾', text: '制作后可抽 1 张牌，或让一名玩家给你 1 件物品。', kind: 'craft' },
  'card-favorofthemice': { name: '鼠之眷顾', text: '制作后可抽 1 张牌，或让一名玩家给你 1 件物品。', kind: 'craft' },
  'card-favoroftherabbits': { name: '兔之眷顾', text: '制作后可抽 1 张牌，或让一名玩家给你 1 件物品。', kind: 'craft' },
  'card-featherrufflers': { name: '羽翼整备', text: '制作后，本回合可额外移动（鹰王朝适用）。', kind: 'craft' },
  'card-foxfolksteel': { name: '狐族之钢', text: '制作后获得「剑」物品与 2 声望，然后弃置此牌。', kind: 'craft', workshopCost: 2 },
  'card-foxlaborers': { name: '狐族劳工', text: '基础制作卡，制作后获得对应分数。', kind: 'craft' },
  'card-foxpartisans': { name: '狐族游击队', text: '作为防守方参与战斗时，可移除攻击者 1 枚士兵。', kind: 'craft' },
  'card-foxsquires': { name: '狐族侍从', text: '基础制作卡，制作后获得对应分数。', kind: 'craft' },
  'card-friendofthefoxes': { name: '狐之友', text: '制作后，与狐族玩家关系 +1（流浪者适用）。', kind: 'craft' },
  'card-friendofthemice': { name: '鼠之友', text: '制作后，与鼠族玩家关系 +1（流浪者适用）。', kind: 'craft' },
  'card-friendoftherabbits': { name: '兔之友', text: '制作后，与兔族玩家关系 +1（流浪者适用）。', kind: 'craft' },
  'card-gentlyusedknapsack': { name: '半旧背包', text: '制作后获得「背包」物品。', kind: 'craft' },
  'card-hiddenwarrens': { name: '隐蔽兔穴', text: '制作后可在森林中放置标记（扩展机制）。', kind: 'craft' },
  'card-informants': { name: '线人', text: '制作后可查看一名玩家的手牌。', kind: 'craft' },
  'card-investments': { name: '投资', text: '制作后获得额外资金（河岸商会适用）。', kind: 'craft' },
  'card-leagueofadventrousmice': { name: '冒险鼠联盟', text: '制作后，本回合鼠族士兵可额外移动。', kind: 'craft' },
  'card-lookouts': { name: '瞭望员', text: '制作后，本回合可额外抽牌。', kind: 'craft' },
  'card-masterengravers': { name: '雕刻大师', text: '制作后获得「硬币」收益。', kind: 'craft' },
  'card-miceinabush': { name: '草丛之鼠', text: '战斗开始时可隐藏士兵，免受首轮伤害。', kind: 'craft' },
  'card-militias': { name: '民兵', text: '制作后，本回合在每个征兵处额外放 1 名士兵。', kind: 'craft' },
  'card-mouseinasack': { name: '袋中之鼠', text: '战斗时可用此牌免除一次伤害。', kind: 'craft' },
  'card-mouselaborers': { name: '鼠族劳工', text: '基础制作卡，制作后获得对应分数。', kind: 'craft' },
  'card-mousepartisans': { name: '鼠族游击队', text: '作为防守方参与战斗时，可移除攻击者 1 枚士兵。', kind: 'craft' },
  'card-mousesquires': { name: '鼠族侍从', text: '基础制作卡，制作后获得对应分数。', kind: 'craft' },
  'card-murinebroker': { name: '鼠类掮客', text: '制作后可与一名玩家交换手牌。', kind: 'craft' },
  'card-propagandabureau': { name: '宣传局', text: '制作后可传播同情（林地联盟适用）。', kind: 'craft' },
  'card-protectionracket': { name: '保护费', text: '制作后可从一名玩家处夺取 1 件物品。', kind: 'craft' },
  'card-rabbitlaborers': { name: '兔族劳工', text: '基础制作卡，制作后获得对应分数。', kind: 'craft' },
  'card-rabbitpartisans': { name: '兔族游击队', text: '作为防守方参与战斗时，可移除攻击者 1 枚士兵。', kind: 'craft' },
  'card-rabbitsquires': { name: '兔族侍从', text: '基础制作卡，制作后获得对应分数。', kind: 'craft' },
  'card-raidingparty': { name: '突袭队', text: '制作后，本回合战斗可额外造成 1 点伤害。', kind: 'craft' },
  'card-riversteads': { name: '河畔居所', text: '制作后获得额外资金（河岸商会适用）。', kind: 'craft' },
  'card-rootteabunny': { name: '根茶（兔）', text: '制作后获得「茶」物品，流浪者可用茶额外翻正物品。', kind: 'craft' },
  'card-rootteafox': { name: '根茶（狐）', text: '制作后获得「茶」物品。', kind: 'craft' },
  'card-rootteamouse': { name: '根茶（鼠）', text: '制作后获得「茶」物品。', kind: 'craft' },
  'card-royalclaim': { name: '王室宣言', text: '黎明时可弃置此牌，按你控制的清空地数量获得分数。', kind: 'craft' },
  'card-saboteurs': { name: '破坏者', text: '制作后可移除敌方 1 枚建筑或标记。', kind: 'craft' },
  'card-sappers': { name: '工兵', text: '战斗后可额外移除敌方建筑。', kind: 'craft' },
  'card-scoutingparty': { name: '侦察队', text: '作为攻击方参与战斗时，不受伏击牌影响。', kind: 'craft' },
  'card-settlers': { name: '定居者', text: '制作后，本回合可在空清空地建造。', kind: 'craft' },
  'card-shadowcouncil': { name: '影子议会', text: '制作后可查看法令或改变弃民（扩展机制）。', kind: 'craft' },
  'card-silvertongue': { name: '巧舌如簧', text: '制作后可与一名玩家交易手牌。', kind: 'craft' },
  'card-skycouriers': { name: '空中信使', text: '制作后可抽 1 张牌。', kind: 'craft' },
  'card-smugglerstrail': { name: '走私小径', text: '制作后，本回合可沿森林额外移动。', kind: 'craft' },
  'card-soupkitchens': { name: '施粥处', text: '制作后可恢复 1 件损坏物品。', kind: 'craft' },
  'card-spybird': { name: '间谍（鸟）', text: '制作后可查看一名玩家的手牌（乌鸦适用）。', kind: 'craft' },
  'card-spybunny': { name: '间谍（兔）', text: '制作后可查看一名玩家的手牌（乌鸦适用）。', kind: 'craft' },
  'card-spyfox': { name: '间谍（狐）', text: '制作后可查看一名玩家的手牌（乌鸦适用）。', kind: 'craft' },
  'card-spymouse': { name: '间谍（鼠）', text: '制作后可查看一名玩家的手牌（乌鸦适用）。', kind: 'craft' },
  'card-spynetwork': { name: '间谍网络', text: '制作后可查看多名玩家的手牌。', kind: 'craft' },
  'card-standanddeliver': { name: '站住，交钱！', text: '战斗胜利后可夺取对方 1 件物品。', kind: 'craft' },
  'card-standardbearer': { name: '旗手', text: '制作后，本回合战斗伤害 +1。', kind: 'craft' },
  'card-stewards': { name: '管家', text: '制作后可恢复 1 件损坏物品。', kind: 'craft' },
  'card-supplytrain': { name: '补给列车', text: '制作后，本回合可额外移动两步。', kind: 'craft' },
  'card-swapmeet': { name: '交换会', text: '制作后可与一名玩家交换 1 张手牌。', kind: 'craft' },
  'card-sword': { name: '剑', text: '制作后获得「剑」物品与 2 声望，然后弃置此牌。', kind: 'craft', workshopCost: 2 },
  'card-tactician': { name: '战术家', text: '制作后，本回合可额外执行一个行动。', kind: 'craft' },
  'card-taxcollector': { name: '收税员', text: '制作后可获得对方 1 点资金。', kind: 'craft' },
  'card-thefaithful': { name: '信徒', text: '制作后可增加侍僧（蜥蜴教团适用）。', kind: 'craft' },
  'card-travelgearfox': { name: '狐族行装', text: '制作后获得「靴子」物品。', kind: 'craft' },
  'card-travelgearmouse': { name: '鼠族行装', text: '制作后获得「靴子」物品。', kind: 'craft' },
  'card-tunnels': { name: '地道', text: '制作后，本回合可通过森林移动。', kind: 'craft' },
  'card-woodlandrunners': { name: '林地跑者', text: '制作后，本回合每个征兵处额外放 1 名士兵。', kind: 'craft' },
  'card-agitators': { name: '煽动者', text: '扩展牌：用于传播同情或煽动效果。', kind: 'ext' },
  'card-assimilationists': { name: '同化者', text: '扩展牌：用于同化效果。', kind: 'ext' },
  'card-avisittofriends': { name: '探访朋友', text: '扩展/教程牌，按牌面说明使用。', kind: 'ext' },
  'card-batadset': { name: '蝙蝠扩展·设置', text: '扩展设置说明牌，非游玩卡。', kind: 'ext' },
  'card-batintro': { name: '蝙蝠扩展·介绍', text: '扩展介绍牌，非游玩卡。', kind: 'ext' },
  'card-frogadset': { name: '青蛙扩展·设置', text: '扩展设置说明牌，非游玩卡。', kind: 'ext' },
  'card-frogambush': { name: '青蛙·伏击', text: '扩展伏击牌，按牌面说明使用。', kind: 'ext' },
  'card-frogdominance': { name: '青蛙·支配', text: '扩展支配牌，按牌面说明使用。', kind: 'ext' },
  'card-frogintro': { name: '青蛙扩展·介绍', text: '扩展介绍牌，非游玩卡。', kind: 'ext' },
  'card-frogpartisans': { name: '青蛙·游击队', text: '扩展制作牌，按牌面说明使用。', kind: 'ext' },
  'card-skunkadset': { name: '臭鼬扩展·设置', text: '扩展设置说明牌，非游玩卡。', kind: 'ext' },
  'card-skunkintro': { name: '臭鼬扩展·介绍', text: '扩展介绍牌，非游玩卡。', kind: 'ext' },
}

/** 取卡牌中文翻译；未命中返回 null（页面回退到 rootBoard.ts 的 CARDS.text） */
export function cardTranslation(key: string): CardTranslation | null {
  return CARD_TRANSLATIONS[key] ?? null
}

const CARD_KIND_ZH: Record<CardTranslation['kind'], string> = {
  dominance: '支配卡',
  ambush: '伏击牌',
  craft: '制作卡',
  ext: '扩展/说明牌',
}

/** 把翻译表 kind 或引擎的 CRAFT / DOMINANCE 统一成中文卡牌类型 */
export function cardKindLabel(kind: string): string {
  return CARD_KIND_ZH[kind.toLowerCase() as CardTranslation['kind']] ?? '卡牌'
}

/** 悬浮提示用的完整译文：类型、效果、制作费用；未登记的卡回退到调用方给出的文案 */
export function cardHoverInfo(
  key: string,
  fallback: { kind: string; effect: string; suitZh?: string },
): { name: string; type: string; effect: string; workshopCost: string } {
  const tr = cardTranslation(key)
  const cost = tr?.workshopCost
  return {
    name: tr?.name ?? key,
    type: cardKindLabel(tr?.kind ?? fallback.kind),
    effect: tr?.text ?? fallback.effect,
    workshopCost: cost ? `${cost} 个${fallback.suitZh ?? '对应花色'}工坊` : '—',
  }
}

/* ------------------------------------------------------------------ *
 * 三、派系板 / 顶部术语
 * ------------------------------------------------------------------ */

export const FACTION_TERM_TRANSLATIONS: Record<string, string> = {
  'Birdsong': '黎明',
  'Daylight': '白天',
  'Evening': '黄昏',
  'Craft': '制作',
  'Battle': '战斗',
  'March': '行军',
  'Recruit': '征兵',
  'Build': '建造',
  'Move': '移动',
  'Overwork': '加班',
  'The Decree': '法令',
  'Turmoil': '动荡',
  'Sympathy': '同情',
  'Supporters': '民意',
  'Revolt': '起义',
  'Mobilize': '动员',
  'Train': '训练',
  'Roost': '巢穴',
  'Sawmill': '锯木场',
  'Workshop': '工坊',
  'Officers': '军官',
  'Relationships': '关系',
  'Satchel': '背包',
  'Explore': '探索',
  'Aid': '援助',
  'Quest': '任务',
  'Strike': '突袭',
  'Repair': '修理',
  'Gardens': '花园',
  'Acolytes': '侍僧',
  'Outcast': '弃民',
  'Conspiracies': '阴谋',
  'Trade Posts': '贸易站',
  'Funds': '资金',
  'Services': '服务',
  'For Sale': '待售',
  'Swimmers': '游泳者',
}
