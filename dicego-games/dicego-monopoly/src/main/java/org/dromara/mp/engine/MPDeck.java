package org.dromara.mp.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * 大富翁机会/命运卡堆：两副独立牌堆，带 seed 可复现洗牌，抽空重洗。
 *
 * <p>卡面效果由 {@link MPCard.Kind} 描述，引擎按 kind 执行；卡片内容全部公开，
 * 不属于隐藏信息（与爆炸猫手牌不同），故快照可直接下发当前两张卡堆剩余张数。
 */
public class MPDeck {

    public enum Kind {
        CASH_GAIN,      /** 领取现金 amount */
        CASH_LOSS,      /** 支付现金 amount */
        MOVE_TO,        /** 移动到 targetIndex，经过起点领工资 */
        GO_TO_JAIL,     /** 直接入狱 */
        COLLECT_EACH,   /** 向其他每位玩家收 amount */
        PAY_EACH,       /** 付其他每位玩家 amount */
        GET_OUT_CARD,   /** 获得一张免狱卡 */
        REPAIR          /** 按自有房屋数付费：perHouse/perHotel */
    }

    /** 卡片：id、文案、效果类型、金额参数、目标格、修理费参数。 */
    public record MPCard(String id, String text, Kind kind, int amount, int targetIndex,
                         int perHouse, int perHotel) {
        public static MPCard cash(String id, String text, Kind kind, int amount) {
            return new MPCard(id, text, kind, amount, -1, 0, 0);
        }
        public static MPCard move(String id, String text, int targetIndex) {
            return new MPCard(id, text, Kind.MOVE_TO, 0, targetIndex, 0, 0);
        }
        public static MPCard plain(String id, String text, Kind kind) {
            return new MPCard(id, text, kind, 0, -1, 0, 0);
        }
        public static MPCard repair(String id, String text, int perHouse, int perHotel) {
            return new MPCard(id, text, Kind.REPAIR, 0, -1, perHouse, perHotel);
        }
    }

    private final Random random;
    private final List<MPCard> chance = new ArrayList<>();
    private final List<MPCard> community = new ArrayList<>();
    private final List<MPCard> chanceDiscard = new ArrayList<>();
    private final List<MPCard> communityDiscard = new ArrayList<>();

    public MPDeck(long seed) {
        this.random = new Random(seed);
        chance.addAll(chanceCards());
        community.addAll(communityCards());
        Collections.shuffle(chance, random);
        Collections.shuffle(community, random);
    }

    /** 抽一张机会卡；牌堆空则把弃牌重洗回来。 */
    public MPCard drawChance() {
        return draw(chance, chanceDiscard, chanceCards());
    }

    /** 抽一张命运卡。 */
    public MPCard drawCommunity() {
        return draw(community, communityDiscard, communityCards());
    }

    private MPCard draw(List<MPCard> pile, List<MPCard> discard, List<MPCard> fresh) {
        if (pile.isEmpty()) {
            pile.addAll(discard);
            discard.clear();
            if (pile.isEmpty()) pile.addAll(fresh);
            Collections.shuffle(pile, random);
        }
        MPCard card = pile.remove(pile.size() - 1);
        discard.add(card);
        return card;
    }

    public int chanceSize() { return chance.size(); }
    public int communitySize() { return community.size(); }

    /** 标准机会卡（12 张）。 */
    public static List<MPCard> chanceCards() {
        return List.of(
            MPCard.cash("CH1", "银行支付股息 50", Kind.CASH_GAIN, 50),
            MPCard.cash("CH2", "支付医药费 50", Kind.CASH_LOSS, 50),
            MPCard.move("CH3", "前进到起点，领取 200", 0),
            MPCard.move("CH4", "前进到监狱（只是探监）", 10),
            MPCard.move("CH5", "前进到外滩", 39),
            MPCard.move("CH6", "前进到武汉路", 30),
            MPCard.move("CH7", "后退三格", -3),
            MPCard.plain("CH8", "直接入狱", Kind.GO_TO_JAIL),
            MPCard.cash("CH9", "向每位玩家收取 50", Kind.COLLECT_EACH, 50),
            MPCard.cash("CH10", "付给每位玩家 50", Kind.PAY_EACH, 50),
            MPCard.plain("CH11", "获得免狱卡一张", Kind.GET_OUT_CARD),
            MPCard.repair("CH12", "房屋维修：每房 25、每酒店 100", 25, 100)
        );
    }

    /** 标准命运卡（12 张）。 */
    public static List<MPCard> communityCards() {
        return List.of(
            MPCard.cash("CC1", "银行错误，领取 200", Kind.CASH_GAIN, 200),
            MPCard.cash("CC2", "支付学费 100", Kind.CASH_LOSS, 100),
            MPCard.cash("CC3", "出售股票获得 50", Kind.CASH_GAIN, 50),
            MPCard.cash("CC4", "支付保险费 50", Kind.CASH_LOSS, 50),
            MPCard.move("CC5", "前进到起点，领取 200", 0),
            MPCard.plain("CC6", "直接入狱", Kind.GO_TO_JAIL),
            MPCard.cash("CC7", "遗产继承 100", Kind.CASH_GAIN, 100),
            MPCard.cash("CC8", "向每位玩家收取 50", Kind.COLLECT_EACH, 50),
            MPCard.plain("CC9", "获得免狱卡一张", Kind.GET_OUT_CARD),
            MPCard.repair("CC10", "物业修缮：每房 40、每酒店 100", 40, 100),
            MPCard.cash("CC11", "退还所得税 20", Kind.CASH_GAIN, 20),
            MPCard.cash("CC12", "支付罚款 50", Kind.CASH_LOSS, 50)
        );
    }
}
