package org.dromara.ek.engine;

import org.dromara.ek.domain.EKCard;
import org.dromara.ek.domain.EKCard.CardType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 爆炸猫对局状态机（纯逻辑，无 IO、无锁）。并发串行化由 EkRoom 的 synchronized 方法保证。
 *
 * <p>回合流程：PLAY（可出任意功能牌/组合，或主动结束）→ DRAW（摸 pendingDrawCount 张）→
 * 摸到爆炸猫时若持拆弹猫则进入 RESOLVE_EXPLODE 挂起（本人选插回位置），否则立即出局。
 * SKIP 结束回合不摸牌；ATTACK 结束回合并把下家摸牌数翻倍（可叠加）。
 * 场上只剩一名存活玩家时该玩家获胜。
 *
 * <p><b>隐藏信息约定</b>：Event 只公开牌型/张数/出局者，摸到的具体牌与预见未来看牌
 * 通过 privateBySeat（按玩家名）单独下发，绝不进公共广播。
 */
public class EKBoard {

    /** 回合阶段 */
    public enum Phase { PLAY, RESOLVE_EXPLODE, FINISHED }

    private final List<EKPlayer> players;
    private final EKDeck deck;
    private final long seed;

    private int currentIdx = 0;
    /** 本回合结束时当前玩家要摸的张数；被攻击时翻倍。 */
    private int pendingDrawCount = 1;
    private Phase phase = Phase.PLAY;
    private boolean finished = false;
    private int winnerSeatNo = -1;

    /** 拆弹挂起：等待该座位打拆弹猫并指定插回位置；待插回的爆炸猫单独保存。 */
    private Integer pendingExplodeSeat;
    private EKCard pendingKitten;

    /** 出局顺序（seatNo），用于排名：越晚出局名次越高。 */
    private final List<Integer> eliminationOrder = new ArrayList<>();
    private List<Rank> rankings = List.of();

    public static class EKPlayer {
        private final int seatNo;
        private final String name;
        private final List<EKCard> hand = new ArrayList<>();
        private boolean alive = true;

        public EKPlayer(int seatNo, String name) {
            this.seatNo = seatNo;
            this.name = name;
        }

        public int getSeatNo() { return seatNo; }
        public String getName() { return name; }
        public boolean isAlive() { return alive; }
        public List<EKCard> hand() { return List.copyOf(hand); }
        public int handSize() { return hand.size(); }

        private EKCard find(String cardId) {
            for (EKCard c : hand) if (c.cardId().equals(cardId)) return c;
            return null;
        }

        private EKCard findFirst(CardType type) {
            for (EKCard c : hand) if (c.type() == type) return c;
            return null;
        }
    }

    private EKBoard(List<EKPlayer> players, EKDeck deck, long seed) {
        if (players.size() < 2 || players.size() > 5) {
            throw new IllegalArgumentException("爆炸猫需要 2-5 名玩家");
        }
        this.players = new ArrayList<>(players);
        this.deck = deck;
        this.seed = seed;
    }

    /** 标准开局：每人先发 1 张拆弹猫保底 + 6 张，牌库保留 (人数-1) 张爆炸猫，洗牌。 */
    public static EKBoard deal(Map<Integer, String> seats, long seed) {
        if (seats == null || seats.size() < 2 || seats.size() > 5) {
            throw new IllegalArgumentException("爆炸猫需要 2-5 名玩家");
        }
        List<EKCard> full = EKDeck.shuffled(seed);
        List<EKCard> defuses = new ArrayList<>();
        List<EKCard> kittens = new ArrayList<>();
        List<EKCard> others = new ArrayList<>();
        for (EKCard c : full) {
            switch (c.type()) {
                case DEFUSE -> defuses.add(c);
                case EXPLODING_KITTEN -> kittens.add(c);
                default -> others.add(c);
            }
        }
        List<EKPlayer> players = new ArrayList<>();
        for (Map.Entry<Integer, String> e : new TreeMap<>(seats).entrySet()) {
            players.add(new EKPlayer(e.getKey(), e.getValue()));
        }

        // 每人 1 张拆弹猫保底，再各发 6 张普通牌（轮发）
        for (int i = 0; i < players.size(); i++) {
            players.get(i).hand.add(defuses.remove(defuses.size() - 1));
        }
        int perRound = 6;
        for (int round = 0; round < perRound; round++) {
            for (EKPlayer p : players) p.hand.add(others.remove(others.size() - 1));
        }

        // 牌库只保留 (人数-1) 张爆炸猫，其余爆炸猫移除；与剩余牌一起用 seed 洗成牌库
        List<EKCard> pile = new ArrayList<>(others);
        int keepKittens = players.size() - 1;
        for (int i = 0; i < keepKittens; i++) pile.add(kittens.get(i));
        // 剩余拆弹猫（6 - 人数）也洗回牌库
        pile.addAll(defuses);
        java.util.Collections.shuffle(pile, new java.util.Random(seed ^ 0x5EEDL));

        EKBoard board = new EKBoard(players, new EKDeck(topFirstFromPile(pile)), seed);
        // 炸弹必须在开局前 10 张内，避免开局很久都没有紧张感
        board.deck.ensureKittenInTop(EKDeck.KITTEN_WINDOW, seed ^ 0xA11CEL);
        return board;
    }

    /** 把「末尾为顶」的 pile 转成 EKDeck 期望的「首元素为顶」顺序。 */
    private static List<EKCard> topFirstFromPile(List<EKCard> pileEndTop) {
        List<EKCard> copy = new ArrayList<>(pileEndTop);
        java.util.Collections.reverse(copy);
        return copy;
    }

    /**
     * 测试/复盘：注入固定牌序发牌。order 首元素为牌堆顶，前 7*N 张按「每人先 1 拆弹 + 6 张」简化为
     * 直接轮发 7 张/人，剩余为牌库（首元素为下一张）。不做拆弹保底与爆炸猫裁剪，便于精确断言摸牌序列。
     */
    public static EKBoard dealWithOrder(Map<Integer, String> seats, List<EKCard> order) {
        if (seats == null || seats.size() < 2 || seats.size() > 5) {
            throw new IllegalArgumentException("爆炸猫需要 2-5 名玩家");
        }
        int need = seats.size() * 7 + 1;
        if (order == null || order.size() < need) {
            throw new IllegalArgumentException("牌序不足：需要至少 " + need + " 张，实际 "
                + (order == null ? 0 : order.size()));
        }
        List<EKPlayer> players = new ArrayList<>();
        for (Map.Entry<Integer, String> e : new TreeMap<>(seats).entrySet()) {
            players.add(new EKPlayer(e.getKey(), e.getValue()));
        }
        int idx = 0;
        for (int round = 0; round < 7; round++) {
            for (EKPlayer p : players) p.hand.add(order.get(idx++));
        }
        return new EKBoard(players, new EKDeck(new ArrayList<>(order.subList(idx, order.size()))), 0L);
    }

    // ---- 查询 ----

    public boolean isFinished() { return finished; }
    public long seed() { return seed; }
    public Phase phase() { return phase; }
    public int currentSeatNo() { return players.get(currentIdx).getSeatNo(); }
    public int drawPileSize() { return deck.size(); }

    /** 仅同包规则自检/测试使用：牌堆顶 n 张；业务快照禁止调用（隐藏信息）。 */
    List<EKCard> peekTop(int n) { return deck.peekTop(n); }
    public int pendingDrawCount() { return pendingDrawCount; }
    public Integer pendingExplodeSeat() { return pendingExplodeSeat; }
    public List<Rank> rankings() { return rankings; }
    public int winnerSeatNo() { return winnerSeatNo; }
    public List<EKPlayer> players() { return List.copyOf(players); }

    public EKPlayer playerOf(int seatNo) {
        for (EKPlayer p : players) if (p.getSeatNo() == seatNo) return p;
        return null;
    }

    public int aliveCount() {
        int n = 0;
        for (EKPlayer p : players) if (p.isAlive()) n++;
        return n;
    }

    /** 手牌只读视图（供服务端个性化快照；调用方必须按 viewer 决定是否下发）。 */
    public List<EKCard> handOf(int seatNo) {
        EKPlayer p = playerOf(seatNo);
        return p == null ? List.of() : p.hand();
    }

    /** 拆弹挂起时，本人是否持有可打出的拆弹猫。 */
    public boolean hasDefuse(int seatNo) {
        EKPlayer p = playerOf(seatNo);
        return p != null && p.findFirst(CardType.DEFUSE) != null;
    }

    // ---- 动作 ----

    /**
     * 打功能牌（SKIP / ATTACK / SEE_FUTURE / SHUFFLE / FERAL_CAT）。
     * DEFUSE 只能走 defuse()，EXPLODING_KITTEN 不可主动打。
     * 组合牌走 playCombo()。
     */
    public Outcome playAction(int seatNo, String cardId) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase != Phase.PLAY) return Outcome.rejected("WRONG_PHASE");
        EKPlayer p = playerOf(seatNo);
        if (p == null || !p.isAlive()) return Outcome.rejected("NOT_IN_GAME");
        if (seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");
        EKCard card = p.find(cardId == null ? "" : cardId);
        if (card == null) return Outcome.rejected("CARD_NOT_IN_HAND");
        if (!card.isPlayableAction() || card.type() == CardType.CAT) return Outcome.rejected("CARD_NOT_ACTION");

        Map<String, Map<String, Object>> privateBySeat = new LinkedHashMap<>();
        String effect;
        int targetSeatNo = -1;
        int nextDraw = pendingDrawCount;
        boolean turnEnds = false;

        switch (card.type()) {
            case SKIP -> {
                effect = "SKIP";
                // 跳过：本回合不摸牌，下家恢复摸 1 张（打断攻击叠加）
                nextDraw = 1;
                turnEnds = true;
            }
            case ATTACK -> {
                effect = "ATTACK";
                nextDraw = pendingDrawCount * 2;
                turnEnds = true;
            }
            case SEE_FUTURE -> {
                effect = "SEE_FUTURE";
                privateBySeat.put(p.getName(), Map.of("future", cardViews(deck.peekTop(3))));
            }
            case SHUFFLE -> {
                effect = "SHUFFLE";
                deck.shuffle();
            }
            case FERAL_CAT -> {
                effect = "FERAL_CAT";
                List<EKPlayer> victims = aliveOthers(seatNo);
                if (victims.isEmpty()) return Outcome.rejected("NO_TARGET");
                EKPlayer victim = victims.get(new java.util.Random().nextInt(victims.size()));
                targetSeatNo = victim.getSeatNo();
                EKCard stolen = stealRandom(victim);
                if (stolen != null) {
                    p.hand.add(stolen);
                    privateBySeat.put(p.getName(), Map.of("stolen", cardView(stolen), "from", victim.getName()));
                }
            }
            default -> {
                return Outcome.rejected("CARD_NOT_ACTION");
            }
        }

        p.hand.remove(card);
        if (turnEnds) {
            advanceTurn(nextDraw);
        }
        Event event = new Event("PLAY_ACTION", seatNo, card, effect, targetSeatNo, 0,
            null, null, pendingDrawCount, currentSeatNo(), finished,
            finished ? winnerSeatNo : null, finished ? rankings : List.of(), privateBySeat);
        return new Outcome(true, null, event);
    }

    /**
     * 猫卡组合：从手牌中选出 cardIds，按 catKind 判定组合，从 targetSeatNo 随机偷 1 张。
     * 组合类型：PAIR(2 同) / TRIPLE(3 同) / RUN(3 不同) / FULL_HOUSE(3+2) / RAINBOW(5 全不同)。
     */
    public Outcome playCombo(int seatNo, List<String> cardIds, int targetSeatNo) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase != Phase.PLAY) return Outcome.rejected("WRONG_PHASE");
        EKPlayer p = playerOf(seatNo);
        if (p == null || !p.isAlive()) return Outcome.rejected("NOT_IN_GAME");
        if (seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");
        EKPlayer target = playerOf(targetSeatNo);
        if (target == null || !target.isAlive() || targetSeatNo == seatNo) return Outcome.rejected("INVALID_TARGET");
        if (cardIds == null || cardIds.size() < 2 || cardIds.size() > 5) return Outcome.rejected("INVALID_COMBO");

        List<EKCard> chosen = new ArrayList<>();
        for (String id : cardIds) {
            EKCard c = p.find(id == null ? "" : id);
            if (c == null || !c.isCat()) return Outcome.rejected("INVALID_COMBO");
            chosen.add(c);
        }
        Map<String, Long> counts = new LinkedHashMap<>();
        for (EKCard c : chosen) counts.merge(c.catKind(), 1L, Long::sum);
        String combo = classifyCombo(chosen.size(), counts);
        if (combo == null) return Outcome.rejected("INVALID_COMBO");

        EKCard stolen = stealRandom(target);
        if (stolen == null) return Outcome.rejected("TARGET_NO_CARDS");

        for (EKCard c : chosen) p.hand.remove(c);
        p.hand.add(stolen);
        Map<String, Map<String, Object>> privateBySeat = new LinkedHashMap<>();
        privateBySeat.put(p.getName(), Map.of("stolen", cardView(stolen), "from", target.getName()));
        Event event = new Event("PLAY_COMBO", seatNo, null, combo, targetSeatNo, 0,
            null, null, pendingDrawCount, currentSeatNo(), finished,
            finished ? winnerSeatNo : null, finished ? rankings : List.of(), privateBySeat);
        return new Outcome(true, null, event);
    }

    /** 结束出牌阶段 → 摸 pendingDrawCount 张；逐张判定爆炸猫。 */
    public Outcome endTurn(int seatNo) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase != Phase.PLAY) return Outcome.rejected("WRONG_PHASE");
        EKPlayer p = playerOf(seatNo);
        if (p == null || !p.isAlive()) return Outcome.rejected("NOT_IN_GAME");
        if (seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");

        int toDraw = pendingDrawCount;
        int drawn = 0;
        Map<String, Map<String, Object>> privateBySeat = new LinkedHashMap<>();
        String effect = "DRAW";
        Integer explodedSeatNo = null;
        Integer defusedSeatNo = null;
        boolean resolvedByDefuse = false;

        for (int i = 0; i < toDraw; i++) {
            EKCard card = deck.draw();
            if (card == null) break;
            drawn++;
            if (card.type() == CardType.EXPLODING_KITTEN) {
                EKCard defuse = p.findFirst(CardType.DEFUSE);
                if (defuse != null) {
                    // 挂起等待本人选插回位置；爆炸猫暂存，不进手牌
                    phase = Phase.RESOLVE_EXPLODE;
                    pendingExplodeSeat = seatNo;
                    pendingKitten = card;
                    effect = "EXPLODE_DEFUSE_PENDING";
                    resolvedByDefuse = true;
                    break;
                } else {
                    p.hand.add(card);
                    eliminate(p);
                    explodedSeatNo = seatNo;
                    effect = "EXPLODED_OUT";
                    break;
                }
            } else {
                p.hand.add(card);
            }
        }

        if (!resolvedByDefuse && explodedSeatNo == null) {
            advanceTurn(1);
        } else if (explodedSeatNo != null && !finished) {
            advanceTurn(1);
        }

        Event event = new Event("DRAW", seatNo, null, effect, -1, drawn,
            explodedSeatNo, defusedSeatNo, pendingDrawCount, currentSeatNo(), finished,
            finished ? winnerSeatNo : null, finished ? rankings : List.of(), privateBySeat);
        return new Outcome(true, null, event);
    }

    /**
     * 拆弹（仅 RESOLVE_EXPLODE 挂起态、本人）：打出一张拆弹猫，把暂存的爆炸猫插回牌库 position。
     * position 合法范围 1..min(牌堆+1, 10)，炸弹只能放回前 10 张，由引擎强校验。
     */
    public Outcome defuse(int seatNo, String defuseCardId, int position) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase != Phase.RESOLVE_EXPLODE) return Outcome.rejected("WRONG_PHASE");
        if (pendingExplodeSeat == null || pendingExplodeSeat != seatNo) return Outcome.rejected("NOT_DEFUSE_OWNER");
        EKPlayer p = playerOf(seatNo);
        if (p == null) return Outcome.rejected("NOT_IN_GAME");
        EKCard defuse = p.find(defuseCardId == null ? "" : defuseCardId);
        if (defuse == null || defuse.type() != CardType.DEFUSE) return Outcome.rejected("CARD_NOT_DEFUSE");
        if (position < 1 || position > EKDeck.KITTEN_WINDOW || !deck.insertAt(position, pendingKitten)) {
            return Outcome.rejected("INVALID_POSITION");
        }

        p.hand.remove(defuse);
        pendingExplodeSeat = null;
        pendingKitten = null;
        phase = Phase.PLAY;
        advanceTurn(1);
        Event event = new Event("DEFUSE", seatNo, defuse, "DEFUSE", -1, 0,
            null, seatNo, pendingDrawCount, currentSeatNo(), finished,
            finished ? winnerSeatNo : null, finished ? rankings : List.of(), Map.of());
        return new Outcome(true, null, event);
    }

    // ---- 内部 ----

    /** 推进到下一个存活座位；pendingDraw 传给下家。若只剩一人则终局。 */
    private void advanceTurn(int nextDraw) {
        if (aliveCount() <= 1) {
            finish();
            return;
        }
        for (int step = 1; step <= players.size(); step++) {
            int idx = (currentIdx + step) % players.size();
            if (players.get(idx).isAlive()) {
                currentIdx = idx;
                break;
            }
        }
        pendingDrawCount = nextDraw;
        phase = Phase.PLAY;
    }

    private void eliminate(EKPlayer p) {
        p.alive = false;
        eliminationOrder.add(p.getSeatNo());
        if (aliveCount() <= 1) {
            for (EKPlayer alive : players) {
                if (alive.isAlive()) winnerSeatNo = alive.getSeatNo();
            }
            finish();
        }
    }

    private void finish() {
        finished = true;
        phase = Phase.FINISHED;
        pendingExplodeSeat = null;
        pendingKitten = null;
        rankings = buildRankings();
    }

    /** 冠军 rank1；其余按出局顺序倒序（越晚出局越靠前）。 */
    private List<Rank> buildRankings() {
        List<Integer> rest = new ArrayList<>();
        for (EKPlayer p : players) if (p.getSeatNo() != winnerSeatNo) rest.add(p.getSeatNo());
        // 出局顺序：先出局的在 eliminationOrder 前面；排名要反过来（晚出局靠前）
        List<Integer> byLateOut = new ArrayList<>(rest);
        byLateOut.sort(Comparator.comparingInt((Integer s) -> {
            int at = eliminationOrder.indexOf(s);
            return at < 0 ? Integer.MAX_VALUE : at;
        }).reversed().thenComparingInt(Integer::intValue));

        List<Rank> result = new ArrayList<>(players.size());
        if (winnerSeatNo >= 0) {
            EKPlayer w = playerOf(winnerSeatNo);
            result.add(new Rank(winnerSeatNo, w == null ? "" : w.getName(), 0, 1, 1));
        }
        int rank = 2;
        for (Integer seat : byLateOut) {
            EKPlayer p = playerOf(seat);
            result.add(new Rank(seat, p == null ? "" : p.getName(), 0, 0, rank++));
        }
        return List.copyOf(result);
    }

    private List<EKPlayer> aliveOthers(int seatNo) {
        List<EKPlayer> list = new ArrayList<>();
        for (EKPlayer p : players) if (p.isAlive() && p.getSeatNo() != seatNo) list.add(p);
        return list;
    }

    /** 从目标手牌随机偷 1 张（不泄露给除偷牌者外的任何人）。 */
    private EKCard stealRandom(EKPlayer victim) {
        if (victim.hand.isEmpty()) return null;
        int idx = new java.util.Random().nextInt(victim.hand.size());
        return victim.hand.remove(idx);
    }

    /** 组合判定：返回组合类型或 null。 */
    private static String classifyCombo(int size, Map<String, Long> counts) {
        if (size == 2 && counts.size() == 1) return "PAIR";
        if (size == 3 && counts.size() == 1) return "TRIPLE";
        if (size == 3 && counts.size() == 3) return "RUN";
        if (size == 5 && counts.size() == 2) {
            boolean threeAndTwo = counts.values().stream().anyMatch(v -> v == 3)
                && counts.values().stream().anyMatch(v -> v == 2);
            return threeAndTwo ? "FULL_HOUSE" : null;
        }
        if (size == 5 && counts.size() == 5) return "RAINBOW";
        return null;
    }

    private static Map<String, Object> cardView(EKCard card) {
        if (card == null) return Map.of();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("cardId", card.cardId());
        m.put("type", card.type().name());
        m.put("catKind", card.catKind() == null ? "" : card.catKind());
        return m;
    }

    private static List<Map<String, Object>> cardViews(List<EKCard> cards) {
        List<Map<String, Object>> list = new ArrayList<>(cards.size());
        for (EKCard c : cards) list.add(cardView(c));
        return list;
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
     * 公开事件：card 为打出的功能牌（公开），摸牌只给 drawnCards 不携带具体牌；
     * privateBySeat 由 handler 按玩家名单独下发，绝不进公共广播。
     */
    public record Event(String action, int seatNo, EKCard card, String effect, int targetSeatNo,
                        int drawnCards, Integer explodedSeatNo, Integer defusedSeatNo,
                        int pendingDrawCount, int nextSeatNo, boolean gameOver,
                        Integer winnerSeatNo, List<Rank> rankings,
                        Map<String, Map<String, Object>> privateBySeat) {
    }

    /** 排名：score=1 表示冠军，rank 从 1 起。 */
    public record Rank(int seatNo, String name, int handScore, int score, int rank) {
    }
}
