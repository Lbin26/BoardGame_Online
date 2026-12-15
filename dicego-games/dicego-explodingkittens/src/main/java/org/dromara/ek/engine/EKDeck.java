package org.dromara.ek.engine;

import org.dromara.ek.domain.EKCard;
import org.dromara.ek.domain.EKCard.CardType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * 爆炸猫牌堆：基础版 56 张（4 爆炸猫 / 6 拆弹猫 / 4 跳过 / 4 攻击 / 5 预见未来 /
 * 2 洗牌 / 4 野猫 / 27 普通猫），带 seed 的可复现洗牌。
 *
 * <p>牌堆顺序是<b>隐藏信息</b>，仅通过 size() 与受控的 peekTop(n)（预见未来，只发给本人）暴露。
 * 用 List 末尾作为牌堆顶，draw() 从末尾取，insertAt(position) 的 position=1 表示插到最顶（下一次必摸）。
 */
public class EKDeck {

    /** 基础版牌库构成：count 之和 = 56。 */
    public static final int TOTAL_CARDS = 56;
    public static final int EXPLODING = 4;
    public static final int DEFUSE = 6;
    public static final int SKIP = 4;
    public static final int ATTACK = 4;
    public static final int SEE_FUTURE = 5;
    public static final int SHUFFLE = 2;
    public static final int FERAL_CAT = 4;
    /** 爆炸猫必须待在牌堆顶 n 张内：开局与拆弹插回都受此约束。 */
    public static final int KITTEN_WINDOW = 10;

    private final Random random;
    /** 末尾为牌堆顶。 */
    private final List<EKCard> pile = new ArrayList<>();

    public EKDeck(long seed) {
        this.random = new Random(seed);
        this.pile.addAll(shuffled(seed));
    }

    /** 测试/复盘：注入固定牌序（首元素为牌堆顶）。 */
    public EKDeck(List<EKCard> presetTopFirst) {
        this.random = new Random(0L);
        List<EKCard> reversed = new ArrayList<>(presetTopFirst);
        Collections.reverse(reversed);
        this.pile.addAll(reversed);
    }

    /** 标准 56 张基础版牌库（未洗）。 */
    public static List<EKCard> fullDeck() {
        List<EKCard> cards = new ArrayList<>(TOTAL_CARDS);
        int n = 0;
        for (int i = 0; i < EXPLODING; i++) cards.add(EKCard.of("EK" + (++n), CardType.EXPLODING_KITTEN));
        for (int i = 0; i < DEFUSE; i++) cards.add(EKCard.of("DF" + (++n), CardType.DEFUSE));
        for (int i = 0; i < SKIP; i++) cards.add(EKCard.of("SK" + (++n), CardType.SKIP));
        for (int i = 0; i < ATTACK; i++) cards.add(EKCard.of("AT" + (++n), CardType.ATTACK));
        for (int i = 0; i < SEE_FUTURE; i++) cards.add(EKCard.of("SF" + (++n), CardType.SEE_FUTURE));
        for (int i = 0; i < SHUFFLE; i++) cards.add(EKCard.of("SH" + (++n), CardType.SHUFFLE));
        for (int i = 0; i < FERAL_CAT; i++) cards.add(EKCard.of("FC" + (++n), CardType.FERAL_CAT));
        for (String kind : EKCard.CAT_KINDS) {
            for (int i = 0; i < 3; i++) cards.add(EKCard.cat("CT" + (++n) + "_" + kind, kind));
        }
        return cards;
    }

    /** 按 seed 洗牌（同一 seed 必然得到同一牌序），返回「首元素为牌堆顶」。 */
    public static List<EKCard> shuffled(long seed) {
        List<EKCard> cards = fullDeck();
        Collections.shuffle(cards, new Random(seed));
        return cards;
    }

    /** 抽 1 张牌堆顶；牌堆空返回 null。 */
    public EKCard draw() {
        return pile.isEmpty() ? null : pile.remove(pile.size() - 1);
    }

    public int size() {
        return pile.size();
    }

    public boolean isEmpty() {
        return pile.isEmpty();
    }

    /** 洗牌库（SHUFFLE 功能牌效果）。 */
    public void shuffle() {
        Collections.shuffle(pile, random);
    }

    /**
     * 预见未来：返回牌堆顶 n 张（首元素为下一张），不改变牌堆。
     */
    public List<EKCard> peekTop(int n) {
        int count = Math.max(0, Math.min(n, pile.size()));
        List<EKCard> result = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) result.add(pile.get(pile.size() - i));
        return result;
    }

    /**
     * 确保牌堆顶 n 张里至少有一张爆炸猫。若没有，就把深处的一张炸弹挪到顶 n 张的随机位置。
     * 用独立 seed 保证同局可复现；牌库里根本没有炸弹时（测试注入）直接返回。
     */
    public void ensureKittenInTop(int n, long seed) {
        if (n <= 0 || pile.isEmpty()) return;
        int window = Math.min(n, pile.size());
        for (int i = pile.size() - window; i < pile.size(); i++) {
            if (pile.get(i).type() == CardType.EXPLODING_KITTEN) return;
        }
        List<Integer> deep = new ArrayList<>();
        for (int i = 0; i < pile.size() - window; i++) {
            if (pile.get(i).type() == CardType.EXPLODING_KITTEN) deep.add(i);
        }
        if (deep.isEmpty()) return;
        Random r = new Random(seed);
        EKCard kitten = pile.remove(deep.get(r.nextInt(deep.size())).intValue());
        // 删除后 pile 大小 M，插入索引 i 的顶序号 = M+1-i，要求 i >= M+1-window。
        int start = Math.max(0, pile.size() + 1 - window);
        int end = pile.size();
        pile.add(start + r.nextInt(end - start + 1), kitten);
    }

    /**
     * 拆弹后把爆炸猫插回牌堆。position=1 表示插到最顶（下一次摸到），
     * position=size+1 表示插到最底；合法范围 1..size+1。
     */
    public boolean insertAt(int position, EKCard card) {
        if (position < 1 || position > pile.size() + 1 || card == null) return false;
        int index = pile.size() - (position - 1);
        pile.add(index, card);
        return true;
    }
}
