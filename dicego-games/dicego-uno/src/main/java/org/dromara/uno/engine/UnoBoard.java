package org.dromara.uno.engine;

import org.dromara.uno.domain.UnoCard;
import org.dromara.uno.domain.UnoCard.Color;
import org.dromara.uno.domain.UnoCard.Type;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.LongSupplier;

/**
 * UNO 对局状态机（纯逻辑，无 IO、无锁）。并发串行化由 UnoRoom 的 synchronized 方法保证。
 *
 * <p>规则：2-6 人各发 7 张；起始牌为普通色牌（功能牌按「SKIP 跳过首位 / REVERSE 反转且 2 人等同 SKIP /
 * DRAW2 首位抽 2 并跳过」处理）；跟牌看当前有效颜色或同数字/同功能牌，WILD 任意并可染色；
 * 出倒数第二张后开启 2 秒抓喊窗口：本人可喊，超时后他人可抓，被抓者罚 2 张；
 * 只有无牌可出时才允许摸牌；先出完者胜，得分 = 其余玩家手牌分之和。
 */
public class UnoBoard {

    /** 出倒数第二张后的抓喊窗口时长。 */
    public static final long UNO_WINDOW_MS = 2_000L;

    private final List<UnoPlayer> players;
    private final UnoDeck deck;
    private final long seed;
    private final LongSupplier clock;

    /** +1 顺时针，-1 逆时针 */
    private int direction = 1;
    private int currentIdx;
    private Color currentColor;
    private boolean finished;
    private int winnerSeatNo = -1;
    private int winnerScore;
    private List<Rank> rankings = List.of();

    /** 已喊 UNO 的座位（出牌 calledUno、窗口内 CALL_UNO 都会加入） */
    private final Set<Integer> unoCalled = new HashSet<>();

    /** 当前待抓喊的座位与截止时间；null 表示没有窗口。 */
    private Integer pendingUnoSeat;
    private long pendingUnoDeadlineMs;

    public static class UnoPlayer {
        private final int seatNo;
        private final String name;
        private final List<UnoCard> hand = new ArrayList<>();

        public UnoPlayer(int seatNo, String name) {
            this.seatNo = seatNo;
            this.name = name;
        }

        public int getSeatNo() { return seatNo; }
        public String getName() { return name; }
        public List<UnoCard> hand() { return List.copyOf(hand); }
        public int handSize() { return hand.size(); }

        private UnoCard find(String cardId) {
            for (UnoCard c : hand) {
                if (c.cardId().equals(cardId)) return c;
            }
            return null;
        }
    }

    private UnoBoard(List<UnoPlayer> players, UnoDeck deck, long seed, LongSupplier clock) {
        if (players.size() < 2 || players.size() > 6) {
            throw new IllegalArgumentException("UNO 需要 2-6 名玩家");
        }
        this.players = new ArrayList<>(players);
        this.deck = deck;
        this.seed = seed;
        this.clock = clock == null ? System::currentTimeMillis : clock;
    }

    /** 按 seed 洗牌并发牌。 */
    public static UnoBoard deal(Map<Integer, String> seats, long seed) {
        return dealWithOrder(seats, UnoDeck.shuffled(seed), seed);
    }

    /**
     * 注入固定牌序发牌（测试用）：按座位顺序轮流发 7 张，第 15 张起为抽牌堆，
     * 起始牌由抽牌堆翻出（遇 WILD 重翻）。牌序不足时抛 IllegalArgumentException。
     */
    public static UnoBoard dealWithOrder(Map<Integer, String> seats, List<UnoCard> order) {
        return dealWithOrder(seats, order, System::currentTimeMillis);
    }

    /** 注入时钟的固定牌序发牌（抓喊窗口测试用）。 */
    public static UnoBoard dealWithOrder(Map<Integer, String> seats, List<UnoCard> order, LongSupplier clock) {
        return dealWithOrder(seats, order, 0L, clock);
    }

    private static UnoBoard dealWithOrder(Map<Integer, String> seats, List<UnoCard> order, long seed) {
        return dealWithOrder(seats, order, seed, System::currentTimeMillis);
    }

    private static UnoBoard dealWithOrder(Map<Integer, String> seats, List<UnoCard> order, long seed, LongSupplier clock) {
        if (seats == null || seats.size() < 2 || seats.size() > 6) {
            throw new IllegalArgumentException("UNO 需要 2-6 名玩家");
        }
        int need = seats.size() * 7 + 1;
        if (order == null || order.size() < need) {
            throw new IllegalArgumentException("牌序不足：需要至少 " + need + " 张，实际 "
                + (order == null ? 0 : order.size()));
        }
        List<UnoPlayer> players = new ArrayList<>();
        for (Map.Entry<Integer, String> e : new TreeMap<>(seats).entrySet()) {
            players.add(new UnoPlayer(e.getKey(), e.getValue()));
        }
        List<UnoCard> ordered = new ArrayList<>(order);
        int idx = 0;
        for (int round = 0; round < 7; round++) {
            for (UnoPlayer p : players) p.hand.add(ordered.get(idx++));
        }
        // 抽牌堆反转：使 draw() 依次返回 order[idx]、order[idx+1]…，便于测试按牌序断言
        List<UnoCard> remaining = new ArrayList<>(ordered.subList(idx, ordered.size()));
        Collections.reverse(remaining);
        UnoBoard board = new UnoBoard(players, new UnoDeck(remaining), seed, clock);
        board.start();
        return board;
    }

    /** 翻起始牌；功能牌对首位玩家（idx 0）生效后开始。 */
    private void start() {
        UnoCard first = deck.drawStartingCard();
        if (first == null) throw new IllegalStateException("牌堆为空，无法翻起始牌");
        deck.discard(first);
        currentColor = first.color();
        switch (first.type()) {
            case SKIP -> currentIdx = advance(1);
            case REVERSE -> {
                direction = -direction;
                currentIdx = advance(1);
            }
            case DRAW2 -> {
                drawInto(players.get(0), 2);
                currentIdx = advance(1);
            }
            default -> { /* NUMBER / WILD 已重翻，不会成为起始牌 */ }
        }
    }

    // ---- 查询 ----

    public boolean isFinished() { return finished; }
    public long seed() { return seed; }
    public Color currentColor() { return currentColor; }
    public int direction() { return direction; }
    public int currentSeatNo() { return players.get(currentIdx).getSeatNo(); }
    public UnoCard topCard() { return deck.top(); }
    public int drawPileSize() { return deck.drawPileSize(); }
    public int discardPileSize() { return deck.discardPileSize(); }
    public List<Rank> rankings() { return rankings; }
    public int winnerSeatNo() { return winnerSeatNo; }
    public int winnerScore() { return winnerScore; }
    public boolean isUnoCalled(int seatNo) { return unoCalled.contains(seatNo); }
    public List<UnoPlayer> players() { return List.copyOf(players); }

    public boolean hasPendingUno() { return pendingUnoSeat != null; }
    public int pendingUnoSeat() { return pendingUnoSeat == null ? -1 : pendingUnoSeat; }
    public long pendingUnoDeadlineMs() { return pendingUnoDeadlineMs; }

    /** 本人是否仍处在喊 UNO 的有效窗口内。 */
    public boolean canSelfCallUno(int seatNo) {
        return pendingUnoSeat != null && pendingUnoSeat == seatNo && clock.getAsLong() <= pendingUnoDeadlineMs;
    }

    /** 窗口结束后，其他座位是否可以抓喊。 */
    public boolean canCatchUno(int seatNo) {
        return pendingUnoSeat != null && pendingUnoSeat != seatNo && clock.getAsLong() > pendingUnoDeadlineMs;
    }

    /** 当前座位是否存在至少一张可出的牌。 */
    public boolean hasPlayableCard(int seatNo) {
        UnoPlayer p = playerOf(seatNo);
        if (p == null) return false;
        return p.hand.stream().anyMatch(card -> card.matches(deck.top(), currentColor));
    }

    public UnoPlayer playerOf(int seatNo) {
        for (UnoPlayer p : players) if (p.getSeatNo() == seatNo) return p;
        return null;
    }

    /** 手牌只读视图（供服务端个性化快照；调用方必须按 viewer 决定是否下发）。 */
    public List<UnoCard> handOf(int seatNo) {
        UnoPlayer p = playerOf(seatNo);
        return p == null ? List.of() : p.hand();
    }

    public int handScore(int seatNo) {
        UnoPlayer p = playerOf(seatNo);
        return p == null ? 0 : p.hand.stream().mapToInt(UnoCard::points).sum();
    }

    // ---- 动作 ----

    /** 出牌：座位/轮次/手牌/跟牌校验 → 应用效果与 UNO 惩罚 → 判定胜负。 */
    public Outcome playCard(int seatNo, String cardId, Color chosenColor, boolean calledUno) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        UnoPlayer p = playerOf(seatNo);
        if (p == null) return Outcome.rejected("NOT_IN_GAME");
        if (seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");
        UnoCard card = p.find(cardId == null ? "" : cardId);
        if (card == null) return Outcome.rejected("CARD_NOT_IN_HAND");
        if (!card.matches(deck.top(), currentColor)) return Outcome.rejected("CARD_MISMATCH");
        if (card.isWild() && (chosenColor == null || chosenColor == Color.WILD)) {
            return Outcome.rejected("COLOR_REQUIRED");
        }

        p.hand.remove(card);
        deck.discard(card);
        currentColor = card.isWild() ? chosenColor : card.color();

        // 新动作会终结上一轮抓喊窗口；本轮是否喊 UNO 只按剩余 1 张判定
        clearPendingUno();
        unoCalled.remove(seatNo);
        boolean unoCalledEvent = false;
        boolean unoWindowOpened = false;
        int penalty = 0;
        if (p.hand.size() == 1) {
            if (calledUno) {
                unoCalled.add(seatNo);
                unoCalledEvent = true;
            } else {
                pendingUnoSeat = seatNo;
                pendingUnoDeadlineMs = clock.getAsLong() + UNO_WINDOW_MS;
                unoWindowOpened = true;
            }
        }

        String effect = "NONE";
        int drawn = 0;
        switch (card.type()) {
            case SKIP -> {
                currentIdx = advance(2);
                effect = "SKIP";
            }
            case REVERSE -> {
                direction = -direction;
                currentIdx = advance(players.size() == 2 ? 2 : 1);
                effect = "REVERSE";
            }
            case DRAW2 -> {
                drawn = drawInto(players.get(indexAhead(1)), 2);
                currentIdx = advance(2);
                effect = "DRAW2";
            }
            case WILD_DRAW4 -> {
                drawn = drawInto(players.get(indexAhead(1)), 4);
                currentIdx = advance(2);
                effect = "WILD_DRAW4";
            }
            case WILD, NUMBER -> currentIdx = advance(1);
        }

        boolean gameOver = false;
        if (p.hand.isEmpty()) {
            finished = true;
            winnerSeatNo = seatNo;
            winnerScore = players.stream().filter(other -> other != p)
                .mapToInt(other -> other.hand.stream().mapToInt(UnoCard::points).sum()).sum();
            rankings = buildRankings(p);
            gameOver = true;
        }

        Event event = new Event("PLAY_CARD", seatNo, card, effect, card.isWild() ? chosenColor : null,
            drawn, penalty, unoCalledEvent, currentSeatNo(), gameOver,
            gameOver ? winnerSeatNo : null, gameOver ? rankings : List.of(),
            unoWindowOpened, null, unoWindowOpened ? pendingUnoDeadlineMs : 0L);
        return new Outcome(true, null, event);
    }

    /** 抽 1 张并过牌；只有当前手牌无牌可出时才允许摸牌。 */
    public Outcome draw(int seatNo) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        UnoPlayer p = playerOf(seatNo);
        if (p == null) return Outcome.rejected("NOT_IN_GAME");
        if (seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");
        if (hasPlayableCard(seatNo)) return Outcome.rejected("HAS_PLAYABLE_CARD");
        UnoCard card = deck.draw();
        if (card == null) return Outcome.rejected("DECK_EMPTY");
        clearPendingUno();
        p.hand.add(card);
        currentIdx = advance(1);
        return new Outcome(true, null,
            new Event("DRAW", seatNo, null, "NONE", null, 1, 0, false, currentSeatNo(), false, null, List.of(),
                false, null, 0L));
    }

    /** 本人在 2 秒窗口内喊 UNO；超时后不能再补喊。 */
    public Outcome callUno(int seatNo) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (playerOf(seatNo) == null) return Outcome.rejected("NOT_IN_GAME");
        if (!hasPendingUno()) return Outcome.rejected("NO_UNO_WINDOW");
        if (pendingUnoSeat != seatNo) return Outcome.rejected("NOT_UNO_OWNER");
        if (!canSelfCallUno(seatNo)) return Outcome.rejected("UNO_WINDOW_EXPIRED");
        unoCalled.add(seatNo);
        clearPendingUno();
        return new Outcome(true, null,
            new Event("CALL_UNO", seatNo, null, "NONE", null, 0, 0, true, currentSeatNo(), false, null, List.of(),
                false, null, 0L));
    }

    /** 窗口结束后，其他玩家抓喊；未喊者罚抽 2 张。 */
    public Outcome catchUno(int seatNo) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (playerOf(seatNo) == null) return Outcome.rejected("NOT_IN_GAME");
        if (!hasPendingUno()) return Outcome.rejected("NO_UNO_WINDOW");
        if (pendingUnoSeat == seatNo) return Outcome.rejected("CANNOT_CATCH_SELF");
        if (!canCatchUno(seatNo)) return Outcome.rejected("UNO_WINDOW_OPEN");
        int targetSeat = pendingUnoSeat;
        UnoPlayer target = playerOf(targetSeat);
        int penalty = drawInto(target, 2);
        clearPendingUno();
        return new Outcome(true, null,
            new Event("CATCH_UNO", seatNo, null, "UNO_CAUGHT", null, 0, penalty, false,
                currentSeatNo(), false, null, List.of(), false, targetSeat, 0L));
    }

    // ---- 内部 ----

    /** 返回从 currentIdx 沿当前方向走 steps 步的索引（不修改 currentIdx）。 */
    private int indexAhead(int steps) {
        int i = currentIdx;
        for (int s = 0; s < steps; s++) i = (i + direction + players.size()) % players.size();
        return i;
    }

    private int advance(int steps) {
        currentIdx = indexAhead(steps);
        return currentIdx;
    }

    private void clearPendingUno() {
        pendingUnoSeat = null;
        pendingUnoDeadlineMs = 0L;
    }

    private int drawInto(UnoPlayer p, int count) {
        int drawn = 0;
        for (int i = 0; i < count; i++) {
            UnoCard card = deck.draw();
            if (card == null) break;
            p.hand.add(card);
            drawn++;
        }
        return drawn;
    }

    private List<Rank> buildRankings(UnoPlayer winner) {
        List<UnoPlayer> rest = new ArrayList<>();
        for (UnoPlayer p : players) if (p != winner) rest.add(p);
        rest.sort(Comparator.comparingInt((UnoPlayer p) -> p.hand.stream().mapToInt(UnoCard::points).sum())
            .thenComparingInt(UnoPlayer::getSeatNo));
        List<Rank> ranks = new ArrayList<>(players.size());
        ranks.add(new Rank(winner.getSeatNo(), winner.getName(), 0, winnerScore, 1));
        for (int i = 0; i < rest.size(); i++) {
            UnoPlayer p = rest.get(i);
            int score = p.hand.stream().mapToInt(UnoCard::points).sum();
            ranks.add(new Rank(p.getSeatNo(), p.getName(), score, 0, i + 2));
        }
        return List.copyOf(ranks);
    }

    // ---- 结果类型 ----

    /** 动作结果：ok=false 时 reason 非空，event 为 null。 */
    public record Outcome(boolean ok, String reason, Event event) {
        public static Outcome rejected(String reason) {
            return new Outcome(false, reason, null);
        }
        public boolean ok() { return ok; }
    }

    /**
     * 公开事件：card 仅出牌时非 null（弃牌堆顶公开）；抽牌只给 drawnCards，
     * 绝不携带抽到的具体牌，避免隐藏信息泄露。
     */
    public record Event(String action, int seatNo, UnoCard card, String effect, Color chosenColor,
                        int drawnCards, int penaltyCards, boolean unoCalled, int nextSeatNo,
                        boolean gameOver, Integer winnerSeatNo, List<Rank> rankings,
                        boolean unoWindowOpened, Integer penaltySeatNo, long unoWindowDeadlineMs) {
    }

    /** 排名：handScore 为终局剩余手牌分，score 为胜者赢得的分（其余玩家为 0）。 */
    public record Rank(int seatNo, String name, int handScore, int score, int rank) {
    }
}
