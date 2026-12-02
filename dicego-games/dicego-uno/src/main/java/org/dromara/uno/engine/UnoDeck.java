package org.dromara.uno.engine;

import org.dromara.uno.domain.UnoCard;
import org.dromara.uno.domain.UnoCard.Color;
import org.dromara.uno.domain.UnoCard.Type;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * UNO 牌堆：108 张标准牌，带 seed 的可复现洗牌、抽牌、弃牌与补牌（弃牌堆洗回抽牌堆）。
 * 纯逻辑无锁，并发串行化由 UnoRoom 的 synchronized 方法保证。
 */
public class UnoDeck {

    public static final int TOTAL_CARDS = 108;

    private final Random random;
    private final List<UnoCard> drawPile = new ArrayList<>();
    private final List<UnoCard> discardPile = new ArrayList<>();

    public UnoDeck(long seed) {
        this.random = new Random(seed);
        this.drawPile.addAll(shuffled(seed));
    }

    /** 测试/复盘：注入固定牌序（首元素为牌堆顶）。 */
    public UnoDeck(List<UnoCard> presetOrder) {
        this.random = new Random(0L);
        this.drawPile.addAll(presetOrder);
    }

    /** 4 色各 1 张 0 + 各 2 张 1-9 + 各 2 张 SKIP/REVERSE/DRAW2 + 4 WILD + 4 WILD_DRAW4 = 108 */
    public static List<UnoCard> fullDeck() {
        List<UnoCard> cards = new ArrayList<>(TOTAL_CARDS);
        String[] prefixes = {"R", "Y", "G", "B"};
        Color[] colors = {Color.RED, Color.YELLOW, Color.GREEN, Color.BLUE};
        for (int i = 0; i < colors.length; i++) {
            String p = prefixes[i];
            Color c = colors[i];
            cards.add(UnoCard.number(p + "0", c, 0));
            for (int n = 1; n <= 9; n++) {
                cards.add(UnoCard.number(p + n + "a", c, n));
                cards.add(UnoCard.number(p + n + "b", c, n));
            }
            for (Type t : new Type[]{Type.SKIP, Type.REVERSE, Type.DRAW2}) {
                cards.add(UnoCard.action(p + t.name() + "a", c, t));
                cards.add(UnoCard.action(p + t.name() + "b", c, t));
            }
        }
        for (int i = 1; i <= 4; i++) {
            cards.add(UnoCard.wild("WILD-" + i, Type.WILD));
            cards.add(UnoCard.wild("WD4-" + i, Type.WILD_DRAW4));
        }
        return cards;
    }

    /** 按 seed 洗牌（同一 seed 必然得到同一牌序）。 */
    public static List<UnoCard> shuffled(long seed) {
        List<UnoCard> cards = fullDeck();
        Collections.shuffle(cards, new Random(seed));
        return cards;
    }

    /** 抽 1 张；抽牌堆空时先把弃牌堆（保留顶牌）洗回，仍为空返回 null。 */
    public UnoCard draw() {
        if (drawPile.isEmpty()) recycle();
        return drawPile.isEmpty() ? null : drawPile.remove(drawPile.size() - 1);
    }

    /**
     * 起始翻牌：翻到 WILD / WILD_DRAW4 则放回牌堆底重翻，
     * 保证起始牌一定是普通颜色牌（功能牌效果由 Board 处理）。
     */
    public UnoCard drawStartingCard() {
        for (int i = 0; i < TOTAL_CARDS; i++) {
            UnoCard card = draw();
            if (card == null) return null;
            if (!card.isWild()) return card;
            drawPile.add(0, card);
        }
        return null;
    }

    public void discard(UnoCard card) {
        if (card != null) discardPile.add(card);
    }

    public UnoCard top() {
        return discardPile.isEmpty() ? null : discardPile.get(discardPile.size() - 1);
    }

    public int drawPileSize() {
        return drawPile.size();
    }

    public int discardPileSize() {
        return discardPile.size();
    }

    private void recycle() {
        if (discardPile.size() <= 1) return;
        UnoCard top = discardPile.remove(discardPile.size() - 1);
        drawPile.addAll(discardPile);
        discardPile.clear();
        discardPile.add(top);
        Collections.shuffle(drawPile, random);
    }
}
