package org.dromara.ek.domain;

/**
 * 爆炸猫牌：cardId 全局唯一（出牌/指定时按 id 定位），type 为牌型，
 * catKind 仅对 CAT 普通猫有效（用于对子/三条/葫芦/顺子/彩虹组合判定）。
 */
public record EKCard(String cardId, CardType type, String catKind) {

    public enum CardType {
        /** 爆炸猫：摸到即出局，除非打拆弹猫 */
        EXPLODING_KITTEN,
        /** 拆弹猫：抵消爆炸猫并把爆炸猫插回牌库 */
        DEFUSE,
        /** 跳过：立即结束回合且不摸牌 */
        SKIP,
        /** 攻击：结束回合，下家摸牌数翻倍 */
        ATTACK,
        /** 预见未来：看牌库顶 3 张（仅本人可见） */
        SEE_FUTURE,
        /** 洗牌：重洗牌库 */
        SHUFFLE,
        /** 野猫：从随机玩家手牌随机偷 1 张 */
        FERAL_CAT,
        /** 普通猫：凑组合偷牌 */
        CAT
    }

    /** 基础版 9 种普通猫，每种 3 张，共 27 张，支撑三条(同猫)与彩虹(5种不同猫)。 */
    public static final String[] CAT_KINDS = {
        "BEARD", "BUNNY", "TACO", "MELON", "SPHYNX",
        "CLOWNFISH", "HAPPY", "PARTY", "WATERSLIDE"
    };

    public static EKCard of(String cardId, CardType type) {
        return new EKCard(cardId, type, null);
    }

    public static EKCard cat(String cardId, String catKind) {
        return new EKCard(cardId, CardType.CAT, catKind);
    }

    /** 是否为可主动打出的功能牌（爆炸猫不能主动打）。 */
    public boolean isPlayableAction() {
        return type != CardType.EXPLODING_KITTEN;
    }

    /** 是否为普通猫（可参与组合）。 */
    public boolean isCat() {
        return type == CardType.CAT;
    }
}
