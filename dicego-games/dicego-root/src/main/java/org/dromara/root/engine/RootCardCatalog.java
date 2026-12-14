package org.dromara.root.engine;

import java.util.List;

/**
 * 茂林源记基础牌库（Standard Deck，54 张）静态卡表。
 *
 * <p>数据来源：
 * <ul>
 *   <li>LederCards/cards · content/card-data/root/en-US/rootbasegame.yml —— 卡名、花色、类型、效果原文；</li>
 *   <li>仓库内官方卡图（boardgame-ui/public/art/root/library/card）—— 制作费用、VP、效果数值；</li>
 *   <li>BoardGameGeek 组件表 —— 各花色张数 14/14/13/13，合计 54 张。</li>
 * </ul>
 *
 * <p>effect 为机器可读的效果标签，引擎按标签结算；textZh 用于前端悬浮展示。
 */
public final class RootCardCatalog {

    private RootCardCatalog() {
    }

    public record CardDef(
        String key,
        String nameZh,
        String nameEn,
        String suit,
        String kind,
        int craftCost,
        int vp,
        int copies,
        String effect,
        String textZh
    ) {
    }

    private static CardDef def(String key, String nameZh, String nameEn, String suit, String kind,
                               int craftCost, int vp, int copies, String effect, String textZh) {
        return new CardDef(key, nameZh, nameEn, suit, kind, craftCost, vp, copies, effect, textZh);
    }

    /** 基础牌库全部卡牌定义（按卡图文件名排序） */
    public static final List<CardDef> BASE_DECK = List.of(
        def("card-ambushbird", "伏击！（鸟）", "Ambush!", "BIRD", "AMBUSH", 0, 0, 2,
            "AMBUSH_ANY", "战斗开始时防守方可打出，立即造成 2 点伤害；攻击方可打出同花色伏击牌取消。"),
        def("card-ambushbunny", "伏击！（兔）", "Ambush!", "RABBIT", "AMBUSH", 0, 0, 1,
            "AMBUSH_RABBIT", "只能在兔花色清空地伏击；战斗开始时防守方造成 2 点伤害。"),
        def("card-ambushfox", "伏击！（狐）", "Ambush!", "FOX", "AMBUSH", 0, 0, 1,
            "AMBUSH_FOX", "只能在狐花色清空地伏击；战斗开始时防守方造成 2 点伤害。"),
        def("card-ambushmouse", "伏击！（鼠）", "Ambush!", "MOUSE", "AMBUSH", 0, 0, 1,
            "AMBUSH_MOUSE", "只能在鼠花色清空地伏击；战斗开始时防守方造成 2 点伤害。"),
        def("card-anvil", "铁砧", "Anvil", "FOX", "CRAFT", 1, 2, 1,
            "ITEM:ANVIL", "制作后获得「铁砧」物品与 2 声望，然后弃置此牌。"),
        def("card-armorers", "甲匠", "Armorers", "BIRD", "CRAFT", 1, 0, 2,
            "IGNORE_DAMAGE", "战斗中可弃置此牌，忽略本场战斗中掷骰造成的全部伤害。"),
        def("card-armstrader", "军火商", "Arms Trader", "BIRD", "CRAFT", 2, 2, 1,
            "ITEM:SWORD", "制作后获得「剑」物品与 2 声望，然后弃置此牌。"),
        def("card-avisittofriends", "探访朋友", "A Visit to Friends", "RABBIT", "CRAFT", 1, 1, 1,
            "SCORE:1", "制作后获得 1 声望，然后弃置此牌。"),
        def("card-bakesale", "烘焙义卖", "Bake Sale", "RABBIT", "CRAFT", 2, 3, 1,
            "SCORE:3", "制作后获得 3 声望，然后弃置此牌。"),
        def("card-betterburrowbank", "改良洞穴银行", "Better Burrow Bank", "RABBIT", "CRAFT", 2, 0, 2,
            "DRAW:1", "黎明时可抽 1 张牌，若如此做，选择一名敌人也抽 1 张。"),
        def("card-birdybindle", "鸟形行囊", "Birdy Bindle", "BIRD", "CRAFT", 1, 1, 1,
            "ITEM:BAG", "制作后获得「背包」物品与 1 声望，然后弃置此牌。"),
        def("card-brutaltactics", "残暴战术", "Brutal Tactics", "BIRD", "CRAFT", 2, 0, 2,
            "BATTLE_EXTRA", "作为攻击方参与战斗时可额外造成 1 点伤害，防守方得 1 声望。"),
        def("card-cobbler", "鞋匠", "Cobbler", "RABBIT", "CRAFT", 2, 0, 2,
            "EXTRA_MOVE", "黄昏时可额外移动一次。"),
        def("card-codebreakers", "破译专家", "Codebreakers", "MOUSE", "CRAFT", 1, 0, 2,
            "PEEK_HAND", "白天一次，可查看一名玩家的手牌。"),
        def("card-commandwarren", "指挥兔穴", "Command Warren", "RABBIT", "CRAFT", 2, 0, 2,
            "BATTLE_START", "白天开始时可发起一场战斗。"),
        def("card-crossbowbird", "弩（鸟）", "Crossbow", "BIRD", "CRAFT", 1, 1, 1,
            "ITEM:CROSSBOW", "制作后获得「弩」物品与 1 声望，然后弃置此牌。"),
        def("card-crossbowmouse", "弩（鼠）", "Crossbow", "MOUSE", "CRAFT", 1, 1, 1,
            "ITEM:CROSSBOW", "制作后获得「弩」物品与 1 声望，然后弃置此牌。"),
        def("card-dominancebird", "支配（鸟）", "Dominance", "BIRD", "DOMINANCE", 0, 0, 1,
            "DOMINANCE_DIAGONAL", "至少 10 声望时可在白天激活；黎明控制两处对角清空地即获胜。"),
        def("card-dominancebunny", "支配（兔）", "Dominance", "RABBIT", "DOMINANCE", 0, 0, 1,
            "DOMINANCE_SUIT", "至少 10 声望时可在白天激活；黎明控制 3 处兔花色清空地即获胜。"),
        def("card-dominancefox", "支配（狐）", "Dominance", "FOX", "DOMINANCE", 0, 0, 1,
            "DOMINANCE_SUIT", "至少 10 声望时可在白天激活；黎明控制 3 处狐花色清空地即获胜。"),
        def("card-dominancemouse", "支配（鼠）", "Dominance", "MOUSE", "DOMINANCE", 0, 0, 1,
            "DOMINANCE_SUIT", "至少 10 声望时可在白天激活；黎明控制 3 处鼠花色清空地即获胜。"),
        def("card-favorofthefoxes", "狐之眷顾", "Favor of the Foxes", "FOX", "CRAFT", 3, 0, 1,
            "REMOVE_SUIT:FOX", "移除所有狐花色清空地中的敌方棋子，然后弃置此牌。"),
        def("card-favorofthemice", "鼠之眷顾", "Favor of the Mice", "MOUSE", "CRAFT", 3, 0, 1,
            "REMOVE_SUIT:MOUSE", "移除所有鼠花色清空地中的敌方棋子，然后弃置此牌。"),
        def("card-favoroftherabbits", "兔之眷顾", "Favor of the Rabbits", "RABBIT", "CRAFT", 3, 0, 1,
            "REMOVE_SUIT:RABBIT", "移除所有兔花色清空地中的敌方棋子，然后弃置此牌。"),
        def("card-foxfolksteel", "狐族之钢", "Foxfolk Steel", "FOX", "CRAFT", 2, 2, 1,
            "ITEM:SWORD", "制作后获得「剑」物品与 2 声望，然后弃置此牌。"),
        def("card-gentlyusedknapsack", "半旧背包", "Gently Used Knapsack", "FOX", "CRAFT", 1, 1, 1,
            "ITEM:BAG", "制作后获得「背包」物品与 1 声望，然后弃置此牌。"),
        def("card-investments", "投资", "Investments", "MOUSE", "CRAFT", 2, 3, 1,
            "SCORE:3", "制作后获得 3 声望，然后弃置此牌。"),
        def("card-mouseinasack", "袋中之鼠", "Mouse-in-a-Sack", "MOUSE", "CRAFT", 1, 1, 1,
            "ITEM:BAG", "制作后获得「背包」物品与 1 声望，然后弃置此牌。"),
        def("card-protectionracket", "保护费", "Protection Racket", "FOX", "CRAFT", 2, 3, 1,
            "SCORE:3", "制作后获得 3 声望，然后弃置此牌。"),
        def("card-rootteabunny", "根茶（兔）", "Root Tea", "RABBIT", "CRAFT", 1, 2, 1,
            "ITEM:TEA", "制作后获得「茶」物品与 2 声望，然后弃置此牌。"),
        def("card-rootteafox", "根茶（狐）", "Root Tea", "FOX", "CRAFT", 1, 2, 1,
            "ITEM:TEA", "制作后获得「茶」物品与 2 声望，然后弃置此牌。"),
        def("card-rootteamouse", "根茶（鼠）", "Root Tea", "MOUSE", "CRAFT", 1, 2, 1,
            "ITEM:TEA", "制作后获得「茶」物品与 2 声望，然后弃置此牌。"),
        def("card-royalclaim", "王室宣言", "Royal Claim", "BIRD", "CRAFT", 4, 0, 1,
            "SCORE_PER_CLEARING", "黎明时可弃置此牌，按你控制的清空地数量获得声望。"),
        def("card-sappers", "工兵", "Sappers", "BIRD", "CRAFT", 1, 0, 2,
            "DEFEND_EXTRA", "作为防守方参与战斗时可弃置此牌，额外造成 1 点伤害。"),
        def("card-scoutingparty", "侦察队", "Scouting Party", "MOUSE", "CRAFT", 2, 0, 2,
            "IGNORE_AMBUSH", "作为攻击方参与战斗时，不受伏击牌影响。"),
        def("card-smugglerstrail", "走私小径", "Smuggler's Trail", "RABBIT", "CRAFT", 1, 1, 1,
            "ITEM:BAG", "制作后获得「背包」物品与 1 声望，然后弃置此牌。"),
        def("card-standanddeliver", "站住，交钱！", "Stand and Deliver!", "FOX", "CRAFT", 3, 0, 2,
            "STEAL_RANDOM", "黎明时可随机抽取一名敌人 1 张牌；若如此做，对方得 1 声望。"),
        def("card-sword", "剑", "Sword", "MOUSE", "CRAFT", 2, 2, 1,
            "ITEM:SWORD", "制作后获得「剑」物品与 2 声望，然后弃置此牌。"),
        def("card-taxcollector", "收税员", "Tax Collector", "FOX", "CRAFT", 2, 0, 3,
            "DRAW:1", "白天一次，可移除自己 1 名士兵并抽 1 张牌。"),
        def("card-travelgearfox", "狐族行装", "Travel Gear", "FOX", "CRAFT", 1, 1, 1,
            "ITEM:BOOT", "制作后获得「靴子」物品与 1 声望，然后弃置此牌。"),
        def("card-travelgearmouse", "鼠族行装", "Travel Gear", "MOUSE", "CRAFT", 1, 1, 1,
            "ITEM:BOOT", "制作后获得「靴子」物品与 1 声望，然后弃置此牌。"),
        def("card-woodlandrunners", "林地跑者", "Woodland Runners", "BIRD", "CRAFT", 1, 1, 1,
            "ITEM:BOOT", "制作后获得「靴子」物品与 1 声望，然后弃置此牌。")
    );

    public static CardDef byKey(String key) {
        for (CardDef d : BASE_DECK) {
            if (d.key().equals(key)) return d;
        }
        return null;
    }
}
