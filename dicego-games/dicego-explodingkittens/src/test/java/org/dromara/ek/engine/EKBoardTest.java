package org.dromara.ek.engine;

import org.dromara.ek.domain.EKCard;
import org.dromara.ek.domain.EKCard.CardType;
import org.dromara.ek.engine.EKBoard.EKPlayer;
import org.dromara.ek.engine.EKBoard.Outcome;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 爆炸猫核心规则单测：发牌保底、拆弹插回、攻击叠加、跳过、组合判定、胜负。 */
class EKBoardTest {

    private static Map<Integer, String> seats(int n) {
        Map<Integer, String> seats = new java.util.TreeMap<>();
        for (int i = 1; i <= n; i++) seats.put(i, "P" + i);
        return seats;
    }

    /** 固定牌序：前 7*N 张按顺序轮发为手牌，其余为牌库（首元素为下一张摸牌）。 */
    private static List<EKCard> dealOrder(int players, List<EKCard> handPool, EKCard... deckTopFirst) {
        List<EKCard> all = new ArrayList<>(handPool);
        all.addAll(List.of(deckTopFirst));
        return all;
    }

    /** 造 N 人各 7 张普通猫手牌（卡号全局唯一）。 */
    private static List<EKCard> plainHands(int players) {
        List<EKCard> pool = new ArrayList<>();
        int n = 0;
        for (int p = 1; p <= players; p++) {
            for (int i = 0; i < 7; i++) pool.add(cat("H" + (++n), "TACO"));
        }
        return pool;
    }

    private static EKCard k(String id) { return EKCard.of(id, CardType.EXPLODING_KITTEN); }
    private static EKCard df(String id) { return EKCard.of(id, CardType.DEFUSE); }
    private static EKCard at(String id) { return EKCard.of(id, CardType.ATTACK); }
    private static EKCard sk(String id) { return EKCard.of(id, CardType.SKIP); }
    private static EKCard cat(String id, String kind) { return EKCard.cat(id, kind); }

    /**
     * 把 handPool 里第 seat 人的第 slot 张替换为指定牌。
     * dealWithOrder 是轮发：索引 = slot * 玩家数 + (seat-1)。
     */
    private static void setHand(List<EKCard> handPool, int seat, int slot, EKCard card) {
        int players = handPool.size() / 7;
        handPool.set(slot * players + (seat - 1), card);
    }

    @Test
    void deal_givesEachPlayerOneDefuse_andDeckSize() {
        int players = 4;
        EKBoard board = EKBoard.deal(seats(players), 12345L);
        assertEquals(players, board.players().size());
        for (EKPlayer p : board.players()) {
            assertEquals(1, p.hand().stream().filter(c -> c.type() == CardType.DEFUSE).count(),
                p.getName() + " 应有且仅有 1 张起手拆弹猫");
            assertEquals(7, p.handSize());
        }
        // 牌库 = 56 - 4*7(手牌) - 1(丢弃的多余爆炸猫：4张里只保留 人数-1=3 张) = 27
        int expectedDeck = EKDeck.TOTAL_CARDS - players * 7 - (EKDeck.EXPLODING - (players - 1));
        assertEquals(expectedDeck, board.drawPileSize());
    }

    @Test
    void deal_alwaysKeepsKittenInTopTen() {
        for (long seed = 0; seed < 60; seed++) {
            EKBoard board = EKBoard.deal(seats(4), seed);
            assertTrue(board.peekTop(EKDeck.KITTEN_WINDOW).stream()
                    .anyMatch(c -> c.type() == CardType.EXPLODING_KITTEN),
                "seed=" + seed + " 开局前 10 张必须有爆炸猫");
        }
    }

    @Test
    void defuse_rejectsPositionDeeperThanTen() {
        List<EKCard> hands = plainHands(2);
        setHand(hands, 1, 0, df("D1"));
        List<EKCard> deck = new ArrayList<>();
        deck.add(k("K1"));
        for (int i = 0; i < 10; i++) deck.add(cat("X" + i, "BEARD"));
        EKBoard board = EKBoard.dealWithOrder(seats(2), dealOrder(2, hands, deck.toArray(new EKCard[0])));

        assertTrue(board.endTurn(1).ok());
        assertEquals(EKBoard.Phase.RESOLVE_EXPLODE, board.phase());
        Outcome tooDeep = board.defuse(1, "D1", 11);
        assertFalse(tooDeep.ok());
        assertEquals("INVALID_POSITION", tooDeep.reason());
        assertEquals(EKBoard.Phase.RESOLVE_EXPLODE, board.phase());
        assertTrue(board.defuse(1, "D1", 10).ok());
    }

    @Test
    void draw_hitKitten_withDefuse_entersResolvePhase() {
        List<EKCard> hands = plainHands(2);
        setHand(hands, 1, 0, df("D1"));
        EKBoard board = EKBoard.dealWithOrder(seats(2), dealOrder(2, hands, k("K1"), cat("X", "BEARD")));

        Outcome out = board.endTurn(1);
        assertTrue(out.ok(), out.reason());
        assertEquals("EXPLODE_DEFUSE_PENDING", out.event().effect());
        assertEquals(EKBoard.Phase.RESOLVE_EXPLODE, board.phase());
        assertEquals(1, board.pendingExplodeSeat());
    }

    @Test
    void defuse_insertAtTop_nextPlayerDrawsKittenAgain() {
        List<EKCard> hands = plainHands(2);
        setHand(hands, 1, 0, df("D1"));
        setHand(hands, 2, 0, df("D2"));
        EKBoard board = EKBoard.dealWithOrder(seats(2), dealOrder(2, hands, k("K1")));

        assertTrue(board.endTurn(1).ok());
        Outcome def = board.defuse(1, "D1", 1); // 插到最顶
        assertTrue(def.ok(), def.reason());
        assertEquals(2, board.currentSeatNo());
        assertEquals(1, board.pendingDrawCount());

        // P2 摸牌 → 又摸到这张爆炸猫，进入拆弹挂起
        Outcome out2 = board.endTurn(2);
        assertTrue(out2.ok(), out2.reason());
        assertEquals("EXPLODE_DEFUSE_PENDING", out2.event().effect());
        assertEquals(2, board.pendingExplodeSeat());
    }

    @Test
    void defuse_rejectsOutOfRangePosition() {
        List<EKCard> hands = plainHands(2);
        setHand(hands, 1, 0, df("D1"));
        EKBoard board = EKBoard.dealWithOrder(seats(2), dealOrder(2, hands, k("K1"), cat("X", "BEARD")));
        board.endTurn(1);
        // 牌库此时剩 1 张，合法 position 为 1..2
        Outcome bad = board.defuse(1, "D1", 99);
        assertFalse(bad.ok());
        assertEquals("INVALID_POSITION", bad.reason());
        // 挂起态未变，仍可正常拆弹
        assertTrue(board.defuse(1, "D1", 2).ok());
    }

    @Test
    void draw_hitKitten_withoutDefuse_eliminatesAndGameOver() {
        // 2 人局：P1 手牌无拆弹，摸到爆炸猫即出局，P2 获胜
        List<EKCard> hands = plainHands(2);
        EKBoard board = EKBoard.dealWithOrder(seats(2), dealOrder(2, hands, k("K1")));

        Outcome out = board.endTurn(1);
        assertTrue(out.ok());
        assertEquals("EXPLODED_OUT", out.event().effect());
        assertEquals(1, out.event().explodedSeatNo());
        assertTrue(board.isFinished());
        assertEquals(2, board.winnerSeatNo());
        assertEquals(2, board.rankings().size());
        assertEquals(2, board.rankings().get(0).seatNo()); // 冠军是 P2
    }

    @Test
    void attack_doublesNextDraw_andSkippedBySkip() {
        List<EKCard> hands = plainHands(2);
        setHand(hands, 1, 0, at("A1"));
        setHand(hands, 2, 0, at("A2"));
        EKBoard board = EKBoard.dealWithOrder(seats(2), dealOrder(2, hands, cat("X", "BEARD")));

        assertTrue(board.playAction(1, "A1").ok());
        assertEquals(2, board.currentSeatNo());
        assertEquals(2, board.pendingDrawCount());

        assertTrue(board.playAction(2, "A2").ok());
        assertEquals(1, board.currentSeatNo());
        assertEquals(4, board.pendingDrawCount());
    }

    @Test
    void skip_endsTurnWithoutDrawing_andResetsPending() {
        List<EKCard> hands = plainHands(2);
        setHand(hands, 1, 0, at("A1"));
        setHand(hands, 2, 0, sk("S1"));
        EKBoard board = EKBoard.dealWithOrder(seats(2),
            dealOrder(2, hands, cat("X", "BEARD"), cat("Y", "BEARD")));

        assertTrue(board.playAction(1, "A1").ok()); // P2 待摸 2
        assertEquals(2, board.pendingDrawCount());
        assertTrue(board.playAction(2, "S1").ok()); // P2 跳过，P1 恢复摸 1
        assertEquals(1, board.currentSeatNo());
        assertEquals(1, board.pendingDrawCount());
    }

    @Test
    void seeFuture_isPrivate_onlyToActor() {
        List<EKCard> hands = plainHands(2);
        setHand(hands, 1, 0, EKCard.of("S1", CardType.SEE_FUTURE));
        EKBoard board = EKBoard.dealWithOrder(seats(2),
            dealOrder(2, hands, cat("F1", "TACO"), cat("F2", "MELON"), cat("F3", "HAPPY")));

        Outcome out = board.playAction(1, "S1");
        assertTrue(out.ok(), out.reason());
        assertTrue(out.event().privateBySeat().containsKey("P1"));
        assertFalse(out.event().privateBySeat().containsKey("P2"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> future = (List<Map<String, Object>>) out.event().privateBySeat().get("P1").get("future");
        assertEquals(3, future.size());
    }

    @Test
    void combo_pair_detected_andStealsOneCard() {
        List<EKCard> hands = plainHands(2);
        setHand(hands, 1, 0, cat("C1", "BEARD"));
        setHand(hands, 1, 1, cat("C2", "BEARD"));
        EKBoard board = EKBoard.dealWithOrder(seats(2), dealOrder(2, hands, cat("X", "MELON")));

        int before = board.handOf(2).size();
        Outcome pair = board.playCombo(1, List.of("C1", "C2"), 2);
        assertTrue(pair.ok(), pair.reason());
        assertEquals("PAIR", pair.event().effect());
        assertEquals(before - 1, board.handOf(2).size());
        assertEquals(6, board.handOf(1).size()); // 出 2 张 + 偷 1 张：7 - 2 + 1 = 6
        assertTrue(pair.event().privateBySeat().containsKey("P1"));
        assertFalse(pair.event().privateBySeat().containsKey("P2"));
    }

    @Test
    void combo_invalidSet_rejected() {
        List<EKCard> hands = plainHands(2);
        setHand(hands, 1, 0, cat("C1", "BEARD"));
        setHand(hands, 1, 1, cat("C2", "BEARD"));
        setHand(hands, 1, 2, cat("C3", "BEARD"));
        setHand(hands, 1, 3, cat("C4", "BUNNY")); // 3+1，非法的 4 张组合
        EKBoard board = EKBoard.dealWithOrder(seats(2), dealOrder(2, hands, cat("X", "MELON")));

        Outcome bad = board.playCombo(1, List.of("C1", "C2", "C3", "C4"), 2);
        assertFalse(bad.ok());
        assertEquals("INVALID_COMBO", bad.reason());
    }
}
