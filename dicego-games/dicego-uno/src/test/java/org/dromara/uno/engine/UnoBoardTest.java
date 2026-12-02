package org.dromara.uno.engine;

import org.dromara.uno.domain.UnoCard;
import org.dromara.uno.domain.UnoCard.Color;
import org.dromara.uno.domain.UnoCard.Type;
import org.dromara.uno.engine.UnoBoard.Outcome;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UNO 规则引擎测试：全部通过注入固定牌序（dealWithOrder）保证确定性，不依赖随机 seed。
 */
class UnoBoardTest {

    private static final Map<Integer, String> TWO = Map.of(1, "Alice", 2, "Bob");
    private static final Map<Integer, String> THREE = Map.of(1, "Alice", 2, "Bob", 3, "Carol");

    private static UnoCard n(String id, Color c, int number) { return UnoCard.number(id, c, number); }
    private static UnoCard f(String id, Color c, Type t) { return UnoCard.action(id, c, t); }
    private static UnoCard w(String id, Type t) { return UnoCard.wild(id, t); }

    /** 手牌：前置指定牌 + 蓝色 1 填充到 7 张 */
    private static List<UnoCard> hand(String prefix, UnoCard... first) {
        List<UnoCard> h = new ArrayList<>(Arrays.asList(first));
        for (int i = h.size(); i < 7; i++) h.add(n(prefix + i, Color.BLUE, 1));
        return h;
    }

    private static List<UnoCard> drawPile(int count) {
        List<UnoCard> cards = new ArrayList<>();
        for (int i = 1; i <= count; i++) cards.add(n("D" + i, Color.BLUE, 1));
        return cards;
    }

    private static List<UnoCard> dealOrder(List<UnoCard> alice, List<UnoCard> bob,
                                            UnoCard start, List<UnoCard> draw) {
        List<UnoCard> all = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            all.add(alice.get(i));
            all.add(bob.get(i));
        }
        all.add(start);
        all.addAll(draw);
        return all;
    }

    private static UnoBoard board(List<UnoCard> alice, List<UnoCard> bob,
                                  UnoCard start, List<UnoCard> draw) {
        return UnoBoard.dealWithOrder(TWO, dealOrder(alice, bob, start, draw));
    }

    @Test
    void numberCardMatchesByNumberEvenWhenColorDiffers() {
        UnoBoard b = board(hand("A", n("Y3", Color.YELLOW, 3)), hand("B"),
            n("R3", Color.RED, 3), drawPile(5));

        assertEquals(1, b.currentSeatNo());
        Outcome out = b.playCard(1, "Y3", null, false);

        assertTrue(out.ok(), out.reason());
        assertEquals("NONE", out.event().effect());
        assertEquals(2, b.currentSeatNo());
        assertEquals(Color.YELLOW, b.currentColor());
    }

    @Test
    void colorMatchAllowsAnyCardOfCurrentColor() {
        UnoBoard b = board(hand("A", n("R5", Color.RED, 5)), hand("B"),
            n("R3", Color.RED, 3), drawPile(5));

        Outcome out = b.playCard(1, "R5", null, false);

        assertTrue(out.ok(), out.reason());
        assertEquals(2, b.currentSeatNo());
        assertEquals(Color.RED, b.currentColor());
        // 非同色且非同数字应被拒绝
        assertFalse(b.playCard(2, "B1", null, false).ok());
    }

    @Test
    void skipCardSkipsNextPlayer() {
        UnoBoard b = board(hand("A", f("RS1", Color.RED, Type.SKIP)), hand("B"),
            n("R3", Color.RED, 3), drawPile(5));

        Outcome out = b.playCard(1, "RS1", null, false);

        assertTrue(out.ok(), out.reason());
        assertEquals("SKIP", out.event().effect());
        assertEquals(1, b.currentSeatNo(), "2 人局 SKIP 后应轮到出牌者本人");
    }

    @Test
    void reverseReversesDirectionAndSkipsInTwoPlayerGame() {
        UnoBoard two = board(hand("A", f("RR1", Color.RED, Type.REVERSE)), hand("B"),
            n("R3", Color.RED, 3), drawPile(5));
        Outcome out = two.playCard(1, "RR1", null, false);
        assertTrue(out.ok(), out.reason());
        assertEquals(-1, two.direction());
        assertEquals(1, two.currentSeatNo(), "2 人局 REVERSE 等同 SKIP");

        // 3 人局：Alice 出 REVERSE 后轮到逆时针下家 Carol（座位 3）
        List<UnoCard> all = new ArrayList<>();
        List<UnoCard> a = hand("A", f("RR2", Color.RED, Type.REVERSE));
        List<UnoCard> bb = hand("B");
        List<UnoCard> c = hand("C");
        for (int i = 0; i < 7; i++) { all.add(a.get(i)); all.add(bb.get(i)); all.add(c.get(i)); }
        all.add(n("R3b", Color.RED, 3));
        all.addAll(drawPile(5));
        UnoBoard three = UnoBoard.dealWithOrder(THREE, all);
        assertTrue(three.playCard(1, "RR2", null, false).ok());
        assertEquals(3, three.currentSeatNo());
    }

    @Test
    void draw2MakesNextPlayerDrawTwoAndSkip() {
        UnoBoard b = board(hand("A", f("RD1", Color.RED, Type.DRAW2)), hand("B"),
            n("R3", Color.RED, 3), drawPile(5));

        Outcome out = b.playCard(1, "RD1", null, false);

        assertTrue(out.ok(), out.reason());
        assertEquals("DRAW2", out.event().effect());
        assertEquals(2, out.event().drawnCards());
        assertEquals(9, b.handOf(2).size(), "Bob 应从 7 张变成 9 张");
        assertEquals(1, b.currentSeatNo(), "Bob 抽完应被跳过");
    }

    @Test
    void wildCardRequiresChosenColorAndChangesEffectiveColor() {
        UnoBoard b = board(hand("A", w("W1", Type.WILD), n("R5", Color.RED, 5)),
            hand("B", n("B4", Color.BLUE, 4)), n("R3", Color.RED, 3), drawPile(5));

        assertFalse(b.playCard(1, "W1", null, false).ok(), "WILD 不带颜色必须被拒绝");
        Outcome out = b.playCard(1, "W1", Color.BLUE, false);
        assertTrue(out.ok(), out.reason());
        assertEquals(Color.BLUE, b.currentColor());
        assertEquals(Color.BLUE, out.event().chosenColor());
        assertEquals(2, b.currentSeatNo());

        assertTrue(b.playCard(2, "B4", null, false).ok(), "染色后蓝色可跟");
        assertFalse(b.playCard(1, "R5", null, false).ok(), "染色后红色不可跟");
    }

    @Test
    void wildDraw4MakesNextPlayerDrawFour() {
        UnoBoard b = board(hand("A", w("WD1", Type.WILD_DRAW4)), hand("B"),
            n("R3", Color.RED, 3), drawPile(8));

        Outcome out = b.playCard(1, "WD1", Color.GREEN, false);

        assertTrue(out.ok(), out.reason());
        assertEquals("WILD_DRAW4", out.event().effect());
        assertEquals(4, out.event().drawnCards());
        assertEquals(11, b.handOf(2).size());
        assertEquals(Color.GREEN, b.currentColor());
    }

    @Test
    void drawWhenNoPlayableCardPassesTurn() {
        UnoBoard b = board(hand("A", n("B5", Color.BLUE, 5)), hand("B"),
            n("R3", Color.RED, 3), drawPile(5));

        assertFalse(b.playCard(1, "B5", null, false).ok(), "蓝色牌不能跟红色 3");
        Outcome drawn = b.draw(1);

        assertTrue(drawn.ok(), drawn.reason());
        assertEquals(1, drawn.event().drawnCards());
        assertNull(drawn.event().card(), "抽牌事件绝不携带抽到的具体牌");
        assertEquals(8, b.handOf(1).size());
        assertEquals(2, b.currentSeatNo(), "抽到即过");
        assertFalse(b.draw(1).ok(), "不是自己的回合不能抽牌");
    }

    @Test
    void winnerTakesOpponentHandScoreAndRanksFirst() {
        List<UnoCard> alice = List.of(
            f("RS1", Color.RED, Type.SKIP), f("RS2", Color.RED, Type.SKIP),
            f("RR1", Color.RED, Type.REVERSE), f("RR2", Color.RED, Type.REVERSE),
            f("RD1", Color.RED, Type.DRAW2), f("RD2", Color.RED, Type.DRAW2),
            n("R5", Color.RED, 5));
        UnoBoard b = board(alice, hand("B", n("Y9", Color.YELLOW, 9)),
            n("R3", Color.RED, 3), drawPile(10));

        for (String id : List.of("RS1", "RS2", "RR1", "RR2", "RD1", "RD2")) {
            Outcome o = b.playCard(1, id, null, true);
            assertTrue(o.ok(), id + ": " + o.reason());
            assertFalse(o.event().gameOver());
        }
        Outcome last = b.playCard(1, "R5", null, true);

        assertTrue(last.ok(), last.reason());
        assertTrue(last.event().gameOver());
        assertTrue(b.isFinished());
        assertEquals(1, b.winnerSeatNo());
        assertEquals(0, b.handOf(1).size());
        assertEquals(b.handScore(2), b.winnerScore(), "胜者得分 = 其余玩家手牌分之和");
        assertTrue(b.winnerScore() > 0);

        assertEquals(2, b.rankings().size());
        assertEquals(1, b.rankings().get(0).rank());
        assertEquals(1, b.rankings().get(0).seatNo());
        assertEquals(b.winnerScore(), b.rankings().get(0).score());
        assertEquals(2, b.rankings().get(1).rank());
        assertEquals(2, b.rankings().get(1).seatNo());
        assertEquals(b.handScore(2), b.rankings().get(1).handScore());
        assertFalse(b.playCard(2, "B1", null, false).ok(), "终局后不可再出牌");
    }

    @Test
    void drawRejectedWhenPlayableCardExists() {
        UnoBoard b = board(hand("A", n("R5", Color.RED, 5)), hand("B"),
            n("R3", Color.RED, 3), drawPile(5));

        Outcome rejected = b.draw(1);

        assertFalse(rejected.ok());
        assertEquals("HAS_PLAYABLE_CARD", rejected.reason());
        assertEquals(7, b.handOf(1).size());
        assertEquals(1, b.currentSeatNo());
    }

    @Test
    void unoWindowOpensAndSelfCallWithinWindowAvoidsPenalty() {
        AtomicLong clock = new AtomicLong(1_000L);
        List<UnoCard> alice = List.of(
            f("RS1", Color.RED, Type.SKIP), f("RS2", Color.RED, Type.SKIP),
            f("RR1", Color.RED, Type.REVERSE), f("RR2", Color.RED, Type.REVERSE),
            f("RD1", Color.RED, Type.DRAW2), f("RD2", Color.RED, Type.DRAW2),
            n("R5", Color.RED, 5));
        UnoBoard b = UnoBoard.dealWithOrder(TWO,
            dealOrder(alice, hand("B"), n("R3", Color.RED, 3), drawPile(10)), clock::get);

        String[] ids = {"RS1", "RS2", "RR1", "RR2", "RD1", "RD2"};
        for (int i = 0; i < ids.length - 1; i++) {
            assertTrue(b.playCard(1, ids[i], null, false).ok());
        }
        Outcome last = b.playCard(1, ids[ids.length - 1], null, false);

        assertTrue(last.ok());
        assertEquals(0, last.event().penaltyCards(), "开窗口时不自动罚");
        assertTrue(last.event().unoWindowOpened());
        assertTrue(b.hasPendingUno());
        assertEquals(1, b.pendingUnoSeat());
        assertEquals(1, b.handOf(1).size());
        assertFalse(b.canCatchUno(2), "窗口内他人不能抓");

        Outcome selfCall = b.callUno(1);
        assertTrue(selfCall.ok(), selfCall.reason());
        assertFalse(b.hasPendingUno());
        assertTrue(b.isUnoCalled(1));
    }

    @Test
    void unoCatchAfterWindowPenalizesTargetTwoCards() {
        AtomicLong clock = new AtomicLong(1_000L);
        List<UnoCard> alice = List.of(
            f("RS1", Color.RED, Type.SKIP), f("RS2", Color.RED, Type.SKIP),
            f("RR1", Color.RED, Type.REVERSE), f("RR2", Color.RED, Type.REVERSE),
            f("RD1", Color.RED, Type.DRAW2), f("RD2", Color.RED, Type.DRAW2),
            n("R5", Color.RED, 5));
        UnoBoard b = UnoBoard.dealWithOrder(TWO,
            dealOrder(alice, hand("B"), n("R3", Color.RED, 3), drawPile(10)), clock::get);

        String[] ids = {"RS1", "RS2", "RR1", "RR2", "RD1", "RD2"};
        for (int i = 0; i < ids.length - 1; i++) {
            assertTrue(b.playCard(1, ids[i], null, false).ok());
        }
        assertTrue(b.playCard(1, ids[ids.length - 1], null, false).ok());

        clock.addAndGet(UnoBoard.UNO_WINDOW_MS + 1);
        assertFalse(b.canSelfCallUno(1), "超时后本人不能补喊");
        assertEquals("UNO_WINDOW_EXPIRED", b.callUno(1).reason());
        assertTrue(b.canCatchUno(2));

        Outcome caught = b.catchUno(2);
        assertTrue(caught.ok(), caught.reason());
        assertEquals("CATCH_UNO", caught.event().action());
        assertEquals(1, caught.event().penaltySeatNo());
        assertEquals(2, caught.event().penaltyCards());
        assertEquals(3, b.handOf(1).size(), "剩 1 张 + 罚 2 张");
        assertFalse(b.hasPendingUno());
    }

    @Test
    void calledUnoOnPlayAvoidsWindow() {
        List<UnoCard> alice = List.of(
            f("RS1", Color.RED, Type.SKIP), f("RS2", Color.RED, Type.SKIP),
            f("RR1", Color.RED, Type.REVERSE), f("RR2", Color.RED, Type.REVERSE),
            f("RD1", Color.RED, Type.DRAW2), f("RD2", Color.RED, Type.DRAW2),
            n("R5", Color.RED, 5));
        UnoBoard b = board(alice, hand("B"), n("R3", Color.RED, 3), drawPile(10));

        String[] ids = {"RS1", "RS2", "RR1", "RR2", "RD1", "RD2"};
        for (int i = 0; i < ids.length - 1; i++) {
            assertTrue(b.playCard(1, ids[i], null, false).ok());
        }
        Outcome last = b.playCard(1, ids[ids.length - 1], null, true);

        assertTrue(last.ok());
        assertEquals(0, last.event().penaltyCards());
        assertTrue(last.event().unoCalled());
        assertEquals(1, b.handOf(1).size());
        assertTrue(b.isUnoCalled(1));
        assertFalse(b.hasPendingUno(), "出牌时已喊则不开窗口");
    }

    @Test
    void startingActionCardAppliesToFirstPlayer() {
        UnoBoard skip = board(hand("A"), hand("B"), f("RS0", Color.RED, Type.SKIP), List.of());
        assertEquals(2, skip.currentSeatNo(), "起始 SKIP 跳过首位玩家");

        UnoBoard reverse = board(hand("A"), hand("B"), f("RR0", Color.RED, Type.REVERSE), List.of());
        assertEquals(-1, reverse.direction());
        assertEquals(2, reverse.currentSeatNo(), "2 人局起始 REVERSE 等同 SKIP");

        UnoBoard draw2 = board(hand("A"), hand("B"), f("RD0", Color.RED, Type.DRAW2), drawPile(5));
        assertEquals(9, draw2.handOf(1).size(), "起始 DRAW2 让首位玩家抽 2 张");
        assertEquals(2, draw2.currentSeatNo());

        UnoBoard wild = board(hand("A"), hand("B"), w("W0", Type.WILD), drawPile(5));
        assertNotNull(wild.topCard());
        assertFalse(wild.topCard().isWild(), "起始 WILD 必须重翻为普通牌");
    }
}
