package org.dromara.root.engine;

import org.dromara.root.domain.vo.RootSnapshotVO;
import org.dromara.root.enums.RootAction;
import org.dromara.root.enums.RootFaction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 茂林源记完整可玩引擎（自洽精简版）。
 *
 * <p>落地官方核心机制：13 处清空地地图与道路（1:1 复刻用户线稿）、花色统治、三阶段回合（黎明/白天/黄昏）、
 * 搜刮/制作/战斗/行军/建造/布置/支配七种行动、四派系差异化计分与支配胜利条件。
 * 规则按"可玩且自洽"精简：合并行军与战斗的邻接要求，省略法令轨/关系轨等长尾细节，
 * 详见 {@code boardgame-ui/src/constants/rootRules.ts} 的玩家说明。
 *
 * <p>纯逻辑、无 Spring / DB 依赖，便于 JDK17 独立编译验证。并发与快照定制交给 RootRoom。
 */
public class RootEngine {

    public static final int VICTORY_TARGET = 30;
    public static final int ACTIONS_PER_TURN = 3;
    public static final int HAND_LIMIT = 5;
    public static final int DOMINANCE_MIN_VP = 10;

    public enum Phase { WAITING, TURN, FINISHED }

    public enum Step { DAWN, DAY, DUSK }

    public enum ActionResult {
        SUCCESS, NOT_PLAYING, NOT_YOUR_TURN, NO_ACTIONS_LEFT, INVALID_ACTION, PHASE_NOT_DAY,
        GAME_OVER, INVALID_TARGET, NOT_CONTROLLED, NO_SLOTS, NO_RESOURCE, NO_CARD
    }

    /** 黎明/夜晚确认结果：只有全员确认才推进到白天或下一回合 */
    public enum ConfirmResult { SUCCESS, NOT_ALLOWED, NOT_PLAYER, ALREADY_CONFIRMED }


    /** 行动参数：不同行动按需取用，WS 层从 payload 解析 */
    public record ActionParams(
        Integer targetSeatNo,
        String clearingId,
        String targetClearingId,
        String cardKey,
        int count
    ) {
        public static final ActionParams NONE = new ActionParams(null, null, null, null, 0);
    }

    public record Event(long seq, String code, String message, Map<String, Object> data) {
    }

    public record Ranking(int seatNo, String name, String factionName, int vp, int rankNo) {
    }

    /** 卡牌：suit 为 BIRD/RABBIT/FOX/MOUSE，kind 为 CRAFT/DOMINANCE */
    public static class Card {
        private final String key;
        private final String suit;
        private final String name;
        private final String kind;
        private final int vp;

        Card(String key, String suit, String name, String kind, int vp) {
            this.key = key;
            this.suit = suit;
            this.name = name;
            this.kind = kind;
            this.vp = vp;
        }

        public String key() { return key; }
        public String suit() { return suit; }
        public String name() { return name; }
        public String kind() { return kind; }
        public int vp() { return vp; }
    }

    /** 某玩家在某清空地上的棋子堆 */
    public static class PieceStack {
        int warriors;
        int buildings;
        int tokens;

        int total() { return warriors + buildings + tokens; }
    }

    /** 玩家对局态 */
    public static class Player {
        private final int seatNo;
        private final String name;
        private final RootFaction faction;
        private final String capital;
        private final List<Card> hand = new ArrayList<>();
        private int vp;
        private int wood;
        private int items;
        private int reserveWarriors;
        private String dominanceKey;
        private String dominanceSuit;

        Player(int seatNo, String name, RootFaction faction, String capital) {
            this.seatNo = seatNo;
            this.name = name;
            this.faction = faction;
            this.capital = capital;
            this.vp = 0;
            this.wood = faction == RootFaction.MARQUISE ? 3 : 0;
            this.items = faction == RootFaction.VAGABOND ? 3 : 0;
            this.reserveWarriors = 10;
        }

        public int seatNo() { return seatNo; }
        public String name() { return name; }
        public RootFaction faction() { return faction; }
        public int vp() { return vp; }
        public int cards() { return hand.size(); }
        public String dominanceKey() { return dominanceKey; }
        public String dominanceSuit() { return dominanceSuit; }
    }

    private final Random random;
    private final List<Card> deck = new ArrayList<>();
    private int drawPtr;
    private final Map<Integer, Player> players = new LinkedHashMap<>();
    /** clearingId → (seatNo → 棋子堆)，seatNo=0 表示遗迹 RUIN */
    private final Map<String, Map<Integer, PieceStack>> board = new LinkedHashMap<>();
    private final List<Event> events = new ArrayList<>();

    private volatile Phase phase = Phase.WAITING;
    private volatile Step step = Step.DAWN;
    private volatile int round = 1;
    private volatile int currentSeatNo = 0;
    private volatile int actionsLeft = 0;
    /** 当前黎明/夜晚已确认的座位；进入白天时清空 */
    private final Set<Integer> stepConfirms = new LinkedHashSet<>();
    private volatile int winnerSeatNo = 0;
    private volatile long eventSeq = 0;

    public RootEngine(long seed) {
        this.random = new Random(seed);
        initDeck();
    }

    // ---- 初始化 ----

    private void initDeck() {
        String[] suits = {"BIRD", "RABBIT", "FOX", "MOUSE"};
        String[] names = {"伏击", "剑", "烘焙义卖", "根茶", "弩", "狐族之钢", "王室宣言", "侦察队", "甲匠", "工匠"};
        for (String suit : suits) {
            for (int i = 0; i < 12; i++) {
                String name = names[i % names.length];
                int vp = 1 + (i % 3);
                deck.add(new Card("craft-" + suit.toLowerCase() + "-" + i, suit, name, "CRAFT", vp));
            }
            deck.add(new Card("dom-" + suit.toLowerCase(), suit, "支配·" + suit, "DOMINANCE", 0));
        }
        // 洗牌
        for (int i = deck.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            Card t = deck.get(i);
            deck.set(i, deck.get(j));
            deck.set(j, t);
        }
    }

    private Card draw() {
        if (deck.isEmpty()) return null;
        Card c = deck.get(drawPtr % deck.size());
        drawPtr++;
        return c;
    }

    /**
     * 开局：按房间真实座位号建玩家，最小座位先动。座位号与派系一一对应。
     */
    public void startGame(Map<Integer, String> seats) {
        players.clear();
        events.clear();
        board.clear();
        drawPtr = 0;
        List<Integer> sorted = new ArrayList<>(seats.keySet());
        sorted.sort(Integer::compareTo);
        for (Integer seatNo : sorted) {
            String name = seats.get(seatNo);
            RootFaction faction = RootFaction.ofSeat(seatNo);
            if (name == null || faction == null) continue;
            Player p = new Player(seatNo, name, faction, capitalOf(seatNo));
            for (int i = 0; i < 3; i++) {
                Card c = draw();
                if (c != null) p.hand.add(c);
            }
            players.put(seatNo, p);
        }
        initBoard();
        this.phase = Phase.TURN;
        this.round = 1;
        this.currentSeatNo = players.isEmpty() ? 0 : players.keySet().iterator().next();
        this.actionsLeft = ACTIONS_PER_TURN;
        this.step = Step.DAWN;
        this.winnerSeatNo = 0;
        stepConfirms.clear();
        addEvent("GAME_START", "对局开始：先到 " + VICTORY_TARGET + " 声望，或激活支配卡获胜", Map.of());
        if (!players.isEmpty()) {
            addEvent("PHASE_DAWN", "黎明：" + players.get(currentSeatNo).name + " 结算派系效果，等待全员确认",
                Map.of("seatNo", currentSeatNo));
            runDawn(players.get(currentSeatNo));
        }
    }

    /** 兼容重载：按 1..N 建立玩家 */
    public void startGame(List<String> seatOrder) {
        Map<Integer, String> seats = new LinkedHashMap<>();
        for (int i = 0; i < seatOrder.size(); i++) seats.put(i + 1, seatOrder.get(i));
        startGame(seats);
    }

    private static String capitalOf(int seatNo) {
        return switch (seatNo) {
            case 1 -> "c5";   // 猫侯爵：长兔谷（3 槽）
            case 2 -> "c4";   // 鹰王朝：鼠巢
            case 3 -> "c9";   // 林地联盟：狐溪
            case 4 -> "c12";  // 流浪者：火狐坡
            default -> "c1";
        };
    }

    private void initBoard() {
        for (RootBoard.Clearing c : RootBoard.CLEARINGS) board.put(c.id(), new LinkedHashMap<>());
        // 遗迹：由 RootBoard 的 ruin 标记驱动（线稿中的菱形）
        for (String id : RootBoard.ruins()) {
            stack(id, 0).tokens++;
        }
        for (Player p : players.values()) {
            Map<Integer, PieceStack> at = board.get(p.capital);
            PieceStack s = stack(p.capital, p.seatNo);
            switch (p.faction) {
                case MARQUISE -> { s.buildings += 2; s.warriors += 2; }
                case EYRIE -> { s.buildings += 1; s.warriors += 3; }
                case ALLIANCE -> s.tokens += 3;
                case VAGABOND -> s.warriors += 1;
            }
            at.put(p.seatNo, s);
        }
    }

    // ---- 查询 ----

    public Integer seatOf(String playerName) {
        for (Player p : players.values()) if (p.name().equals(playerName)) return p.seatNo();
        return null;
    }

    public Phase phase() { return phase; }
    public Step step() { return step; }
    public Set<Integer> stepConfirms() { return Set.copyOf(stepConfirms); }
    public int round() { return round; }
    public long eventSeq() { return eventSeq; }
    public int winnerSeatNo() { return winnerSeatNo; }
    public int currentSeatNo() { return currentSeatNo; }
    public int actionsLeft() { return actionsLeft; }
    public int deckCount() { return Math.max(0, deck.size() - drawPtr); }

    private PieceStack stack(String clearingId, int seatNo) {
        Map<Integer, PieceStack> at = board.computeIfAbsent(clearingId, k -> new LinkedHashMap<>());
        return at.computeIfAbsent(seatNo, k -> new PieceStack());
    }

    private PieceStack peek(String clearingId, int seatNo) {
        Map<Integer, PieceStack> at = board.get(clearingId);
        return at == null ? null : at.get(seatNo);
    }

    /** 统治判定：士兵+建筑总数最多者；平局或全 0 则无人统治（0） */
    public int rulerOf(String clearingId) {
        Map<Integer, PieceStack> at = board.get(clearingId);
        if (at == null) return 0;
        int best = 0, bestScore = 0;
        boolean tie = false;
        for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
            if (e.getKey() == 0) continue;
            int score = e.getValue().warriors + e.getValue().buildings;
            if (score > bestScore) {
                bestScore = score;
                best = e.getKey();
                tie = false;
            } else if (score == bestScore && score > 0) {
                tie = true;
            }
        }
        return tie ? 0 : best;
    }

    private int onBoardWarriors(int seatNo) {
        int n = 0;
        for (Map<Integer, PieceStack> at : board.values()) {
            PieceStack s = at.get(seatNo);
            if (s != null) n += s.warriors;
        }
        return n;
    }

    private int onBoardBuildings(int seatNo) {
        int n = 0;
        for (Map<Integer, PieceStack> at : board.values()) {
            PieceStack s = at.get(seatNo);
            if (s != null) n += s.buildings;
        }
        return n;
    }

    private int onBoardTokens(int seatNo) {
        int n = 0;
        for (Map<Integer, PieceStack> at : board.values()) {
            PieceStack s = at.get(seatNo);
            if (s != null) n += s.tokens;
        }
        return n;
    }

    private boolean hasCraftPiece(Player p, String suit) {
        if (p.faction == RootFaction.VAGABOND) return p.items > 0;
        for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
            PieceStack s = peek(c.id(), p.seatNo);
            if (s == null) continue;
            boolean piece = p.faction == RootFaction.ALLIANCE ? (s.tokens + s.buildings > 0) : s.buildings > 0;
            if (!piece) continue;
            if (suit.equals("BIRD") || c.suit().name().equals(suit)) return true;
        }
        return false;
    }

    private Card findCard(Player p, String key) {
        for (Card c : p.hand) if (c.key().equals(key)) return c;
        return null;
    }

    // ---- 行动 ----

    /** 兼容旧签名：只有 targetSeatNo 的调用（单测、连续座位场景） */
    public synchronized ActionResult act(String playerName, RootAction action, Integer targetSeatNo) {
        return act(playerName, action, new ActionParams(targetSeatNo, null, null, null, 0));
    }

    public synchronized ActionResult act(String playerName, RootAction action, ActionParams params) {
        if (phase != Phase.TURN) return phase == Phase.FINISHED ? ActionResult.GAME_OVER : ActionResult.NOT_PLAYING;
        Integer seat = seatOf(playerName);
        if (seat == null || seat != currentSeatNo) return ActionResult.NOT_YOUR_TURN;
        if (step != Step.DAY) return ActionResult.PHASE_NOT_DAY;
        if (actionsLeft <= 0) return ActionResult.NO_ACTIONS_LEFT;
        if (action == null) return ActionResult.INVALID_ACTION;
        ActionParams p = params == null ? ActionParams.NONE : params;
        Player self = players.get(seat);
        Map<String, Object> data = new LinkedHashMap<>();

        switch (action) {
            case GATHER -> {
                String id = resolveOwnClearing(self, p.clearingId());
                if (id == null) {
                    addEvent("GATHER_REJECT", "没有可搜刮的己方清空地", Map.of());
                    return ActionResult.NOT_CONTROLLED;
                }
                Card c = draw();
                if (c != null) {
                    self.hand.add(c);
                    data.put("card", c.name());
                }
                addEvent("GATHER", self.name + " 在" + RootBoard.clearing(id).name() + "搜刮，抽 1 张牌", data);
            }
            case CRAFT -> {
                Card card = p.cardKey() == null ? firstCraftable(self) : findCard(self, p.cardKey());
                if (card == null) return ActionResult.NO_CARD;
                if (!hasCraftPiece(self, card.suit())) {
                    data.put("reason", "NO_CRAFT_PIECE");
                    addEvent("CRAFT_REJECT", "缺少" + card.suit() + "花色的制作件", data);
                    return ActionResult.NO_RESOURCE;
                }
                self.hand.remove(card);
                self.vp += card.vp();
                data.put("vp", card.vp());
                data.put("card", card.name());
                addEvent("CRAFT", self.name + " 制作「" + card.name + "」，+" + card.vp() + " 声望", data);
            }
            case DOMINANCE -> {
                Card dom = p.cardKey() == null ? firstDominance(self) : findCard(self, p.cardKey());
                if (dom == null || !"DOMINANCE".equals(dom.kind())) return ActionResult.NO_CARD;
                if (self.vp() < DOMINANCE_MIN_VP) {
                    data.put("need", DOMINANCE_MIN_VP);
                    addEvent("DOMINANCE_REJECT", "至少需要 " + DOMINANCE_MIN_VP + " 声望才能激活支配卡", data);
                    return ActionResult.NO_RESOURCE;
                }
                self.hand.remove(dom);
                self.dominanceKey = dom.key();
                self.dominanceSuit = dom.suit();
                data.put("suit", dom.suit());
                addEvent("DOMINANCE", self.name + " 激活了支配卡（" + dom.suit() + "），改用支配胜利条件", data);
            }
            case PLACE -> {
                String id = validClearing(p.clearingId());
                if (id == null) return ActionResult.INVALID_TARGET;
                RootBoard.Clearing c = RootBoard.clearing(id);
                if (self.faction == RootFaction.ALLIANCE) {
                    // 同情可放在无人统治或有己方同情的清空地（Root 规则：占领需先有同情）
                    int ruler = rulerOf(id);
                    PieceStack own = peek(id, seat);
                    if (ruler != 0 && ruler != seat && (own == null || own.tokens == 0)) {
                        return ActionResult.NOT_CONTROLLED;
                    }
                    stack(id, seat).tokens++;
                    data.put("kind", "TOKEN");
                    addEvent("PLACE", self.name + " 在" + c.name() + "布置同情标记", data);
                } else {
                    if (rulerOf(id) != seat) return ActionResult.NOT_CONTROLLED;
                    if (self.reserveWarriors <= 0) return ActionResult.NO_RESOURCE;
                    self.reserveWarriors--;
                    stack(id, seat).warriors++;
                    data.put("kind", "WARRIOR");
                    addEvent("PLACE", self.name + " 在" + c.name() + "布置 1 名士兵", data);
                }
            }
            case BUILD -> {
                if (self.faction == RootFaction.VAGABOND) return ActionResult.INVALID_ACTION;
                String id = validClearing(p.clearingId());
                if (id == null) return ActionResult.INVALID_TARGET;
                if (rulerOf(id) != seat) return ActionResult.NOT_CONTROLLED;
                // 建筑槽只统计建筑；士兵与标记不占槽（与官方一致）
                if (buildingCount(id) >= RootBoard.clearing(id).slots()) return ActionResult.NO_SLOTS;
                if (self.faction == RootFaction.MARQUISE) {
                    if (self.wood <= 0) return ActionResult.NO_RESOURCE;
                    self.wood--;
                }
                stack(id, seat).buildings++;
                data.put("clearing", RootBoard.clearing(id).name());
                addEvent("BUILD", self.name + " 在" + RootBoard.clearing(id).name() + "建造建筑", data);
            }
            case MOVE -> {
                String from = validClearing(p.clearingId());
                String to = validClearing(p.targetClearingId());
                if (from == null || to == null || from.equals(to)) return ActionResult.INVALID_TARGET;
                if (!RootBoard.adjacent(from, to)) {
                    data.put("reason", "NOT_ADJACENT");
                    addEvent("MOVE_REJECT", "目标清空地与起点不相邻", data);
                    return ActionResult.INVALID_TARGET;
                }
                PieceStack src = peek(from, seat);
                if (src == null || src.warriors <= 0) return ActionResult.NO_RESOURCE;
                int n = p.count() <= 0 ? src.warriors : Math.min(p.count(), src.warriors);
                if (rulerOf(from) != seat && rulerOf(to) != seat) return ActionResult.NOT_CONTROLLED;
                src.warriors -= n;
                stack(to, seat).warriors += n;
                data.put("count", n);
                addEvent("MOVE", self.name + " 行军 " + n + " 名士兵：" + RootBoard.clearing(from).name()
                    + " → " + RootBoard.clearing(to).name(), data);
            }
            case BATTLE -> {
                String targetId = resolveBattleTarget(self, p);
                if (targetId == null) return ActionResult.INVALID_TARGET;
                int attackers = onBoardWarriors(seat);
                if (attackers <= 0) return ActionResult.NO_RESOURCE;
                Map<Integer, PieceStack> at = board.get(targetId);
                int defender = 0, defenderBuildings = 0, defenderTokens = 0;
                for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
                    if (e.getKey() == 0 || e.getKey() == seat) continue;
                    defender += e.getValue().warriors;
                    defenderBuildings += e.getValue().buildings;
                    defenderTokens += e.getValue().tokens;
                }
                if (defender + defenderBuildings + defenderTokens <= 0) return ActionResult.INVALID_TARGET;
                int attackDice = Math.max(random.nextInt(6) + 1, random.nextInt(6) + 1) + Math.min(attackers, 3);
                int defendDice = Math.min(random.nextInt(6) + 1, random.nextInt(6) + 1)
                    + Math.min(defender, 3) + Math.min(defenderBuildings, 2) + (defenderTokens > 0 ? 1 : 0);
                data.put("attack", attackDice);
                data.put("defend", defendDice);
                if (attackDice > defendDice) {
                    // 移除防守方：士兵 → 建筑 → 标记，拆建筑得 1 VP
                    for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
                        if (e.getKey() == 0 || e.getKey() == seat) continue;
                        PieceStack s = e.getValue();
                        if (s.warriors > 0) { s.warriors--; data.put("victim", players.get(e.getKey()).name); break; }
                        if (s.buildings > 0) { s.buildings--; self.vp += 1; data.put("victim", players.get(e.getKey()).name); break; }
                        if (s.tokens > 0) { s.tokens--; data.put("victim", players.get(e.getKey()).name); break; }
                    }
                    addEvent("BATTLE_WIN", self.name + " 在" + RootBoard.clearing(targetId).name()
                        + "获胜（" + attackDice + " vs " + defendDice + "）", data);
                } else {
                    // 攻击方损失 1 名士兵
                    for (Map<Integer, PieceStack> m : board.values()) {
                        PieceStack s = m.get(seat);
                        if (s != null && s.warriors > 0) { s.warriors--; break; }
                    }
                    addEvent("BATTLE_LOSE", self.name + " 在" + RootBoard.clearing(targetId).name()
                        + "失利（" + attackDice + " vs " + defendDice + "），损失 1 士兵", data);
                }
            }
        }

        actionsLeft--;
        checkVictory(self);
        return ActionResult.SUCCESS;
    }

    private String resolveOwnClearing(Player p, String requested) {
        if (requested != null && RootBoard.clearing(requested) != null && hasPresence(p, requested)) {
            return requested;
        }
        for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
            if (hasPresence(p, c.id())) return c.id();
        }
        return null;
    }

    /** 是否有己方存在：统治地，或联盟的同情地（联盟开局无统治地） */
    private boolean hasPresence(Player p, String clearingId) {
        if (rulerOf(clearingId) == p.seatNo) return true;
        PieceStack s = peek(clearingId, p.seatNo);
        return s != null && s.total() > 0;
    }

    private String validClearing(String id) {
        return id != null && RootBoard.clearing(id) != null ? id : null;
    }

    private int buildingCount(String clearingId) {
        int n = 0;
        Map<Integer, PieceStack> at = board.get(clearingId);
        if (at == null) return 0;
        for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
            if (e.getKey() != 0) n += e.getValue().buildings;
        }
        return n;
    }

    private int occupied(String clearingId) {
        int n = 0;
        Map<Integer, PieceStack> at = board.get(clearingId);
        if (at == null) return 0;
        for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
            if (e.getKey() != 0) n += e.getValue().total();
        }
        return n;
    }

    private Card firstCraftable(Player p) {
        for (Card c : p.hand) if (hasCraftPiece(p, c.suit())) return c;
        return p.hand.isEmpty() ? null : p.hand.get(0);
    }

    private Card firstDominance(Player p) {
        for (Card c : p.hand) if ("DOMINANCE".equals(c.kind())) return c;
        return null;
    }

    /** 战斗目标：优先 clearingId；兼容旧协议用 targetSeatNo 找对方棋子最多的清空地 */
    private String resolveBattleTarget(Player self, ActionParams p) {
        if (p.targetClearingId() != null && RootBoard.clearing(p.targetClearingId()) != null) {
            return p.targetClearingId();
        }
        if (p.clearingId() != null && RootBoard.clearing(p.clearingId()) != null) {
            return p.clearingId();
        }
        if (p.targetSeatNo() != null) {
            String best = null;
            int bestCount = 0;
            for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
                PieceStack s = peek(c.id(), p.targetSeatNo());
                if (s == null) continue;
                int n = s.warriors + s.buildings + s.tokens;
                if (n > bestCount) { bestCount = n; best = c.id(); }
            }
            if (best != null) return best;
        }
        // 兜底：任意有敌方棋子的清空地
        for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
            Map<Integer, PieceStack> at = board.get(c.id());
            for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
                if (e.getKey() != 0 && e.getKey() != self.seatNo && e.getValue().total() > 0) return c.id();
            }
        }
        return null;
    }

    // ---- 回合推进 ----

    /**
     * 结束回合：只在白天允许。先进入夜晚结算，但停留在 DUSK 等待全员确认；
     * 确认后才切到下一位玩家的黎明，再等待全员确认才进入白天。
     */
    public synchronized boolean endTurn(String playerName) {
        if (phase != Phase.TURN || step != Step.DAY) return false;
        Integer seat = seatOf(playerName);
        if (seat == null || seat != currentSeatNo) return false;

        Player self = players.get(seat);
        step = Step.DUSK;
        stepConfirms.clear();
        addEvent("PHASE_NIGHT", "夜晚：" + self.name + " 结算声望与手牌，等待全员确认",
            Map.of("seatNo", seat, "durationSec", 5));
        runDusk(self);
        return true;
    }

    /** 确认当前时段：黎明/夜晚都需所有在场玩家确认，白天无需确认 */
    public synchronized ConfirmResult confirmStep(String playerName) {
        if (phase != Phase.TURN || step == Step.DAY) return ConfirmResult.NOT_ALLOWED;
        Integer seat = seatOf(playerName);
        if (seat == null || !players.containsKey(seat)) return ConfirmResult.NOT_PLAYER;
        if (!stepConfirms.add(seat)) return ConfirmResult.ALREADY_CONFIRMED;

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("seatNo", seat);
        data.put("step", step.name());
        addEvent("PHASE_CONFIRM", playerName + " 确认了" + phaseLabel(step) + "（"
            + stepConfirms.size() + "/" + players.size() + "）", data);
        if (stepConfirms.size() >= players.size()) advancePhase();
        return ConfirmResult.SUCCESS;
    }

    private void advancePhase() {
        stepConfirms.clear();
        if (step == Step.DAWN) {
            step = Step.DAY;
            addEvent("PHASE_DAY", "白天开始：轮到 " + players.get(currentSeatNo).name
                + " 行动（" + actionsLeft + " 点）", Map.of("seatNo", currentSeatNo));
            return;
        }

        List<Integer> order = new ArrayList<>(players.keySet());
        int idx = order.indexOf(currentSeatNo);
        int next = order.get((idx + 1) % order.size());
        if (next <= currentSeatNo) round++;
        currentSeatNo = next;
        actionsLeft = ACTIONS_PER_TURN;
        step = Step.DAWN;
        addEvent("PHASE_DAWN", "黎明：" + players.get(next).name + " 结算派系效果，等待全员确认",
            Map.of("seatNo", next, "durationSec", 5));
        runDawn(players.get(next));
    }

    private static String phaseLabel(Step value) {
        return switch (value) {
            case DAWN -> "黎明";
            case DAY -> "白天";
            case DUSK -> "夜晚";
        };
    }

    /** 黎明：只对即将行动的玩家结算其派系自动效果 + 支配判定 */
    private void runDawn(Player p) {
        Map<String, Object> d = new LinkedHashMap<>();
        switch (p.faction) {
            case MARQUISE -> {
                int sawmills = 0;
                for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
                    PieceStack s = peek(c.id(), p.seatNo);
                    if (s != null && s.buildings > 0) sawmills++;
                }
                if (sawmills > 0) { p.wood += sawmills; d.put("wood", sawmills); }
            }
            case EYRIE -> {
                int added = 0;
                for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
                    PieceStack s = peek(c.id(), p.seatNo);
                    if (s != null && s.buildings > 0 && s.warriors < 5 && rulerOf(c.id()) == p.seatNo) {
                        s.warriors++; added++;
                    }
                }
                if (added > 0) d.put("warriors", added);
            }
            case ALLIANCE -> {
                int revolts = 0;
                for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
                    PieceStack s = peek(c.id(), p.seatNo);
                    if (s != null && s.tokens >= 3 && buildingCount(c.id()) < c.slots()) {
                        s.tokens -= 3;
                        s.buildings += 1;
                        p.vp += 3;
                        revolts++;
                    }
                }
                if (revolts > 0) { d.put("revolts", revolts); d.put("vp", revolts * 3); }
            }
            case VAGABOND -> {
                int ruin = 0;
                for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
                    PieceStack s = peek(c.id(), p.seatNo);
                    PieceStack r = peek(c.id(), 0);
                    if (s != null && s.warriors > 0 && r != null && r.tokens > 0) ruin++;
                }
                p.items += ruin > 0 ? 2 : 1;
                d.put("items", ruin > 0 ? 2 : 1);
            }
        }
        if (!d.isEmpty()) addEvent("DAWN", p.name + " 的黎明效果：" + d, d);
        checkDominance(p);
    }

    /** 黄昏：派系计分 + 抽牌弃牌 */
    private void runDusk(Player p) {
        Map<String, Object> d = new LinkedHashMap<>();
        int gain = 0;
        switch (p.faction) {
            case MARQUISE -> {
                // 同类建筑连锁：每类第 n 座 +n 分
                Map<String, Integer> bySuit = new LinkedHashMap<>();
                for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
                    PieceStack s = peek(c.id(), p.seatNo);
                    if (s != null && s.buildings > 0) {
                        String suit = c.suit().name();
                        bySuit.merge(suit, s.buildings, Integer::sum);
                    }
                }
                for (int n : bySuit.values()) gain += n * (n + 1) / 2;
                d.put("kind", "建筑连锁");
            }
            case EYRIE -> {
                int nests = onBoardBuildings(p.seatNo);
                gain = nests;
                d.put("kind", "巢穴 " + nests + " 座");
            }
            case ALLIANCE -> {
                int bases = onBoardBuildings(p.seatNo);
                int sympathy = onBoardTokens(p.seatNo);
                gain = bases * 2 + sympathy / 3;
                d.put("kind", "基地 " + bases + " / 同情 " + sympathy);
            }
            case VAGABOND -> {
                gain = p.items / 2;
                d.put("kind", "物品 " + p.items + " 件");
            }
        }
        if (gain > 0) {
            p.vp += gain;
            d.put("vp", gain);
            addEvent("DUSK", p.name + " 夜晚计分 +" + gain + "（" + d.get("kind") + "）", d);
        }
        // 抽 1 张，弃到手牌上限
        Card c = draw();
        if (c != null && p.hand.size() < HAND_LIMIT + 1) p.hand.add(c);
        while (p.hand.size() > HAND_LIMIT) {
            Card discarded = p.hand.remove(p.hand.size() - 1);
            addEvent("DISCARD", p.name + " 弃置「" + discarded.name() + "」（手牌上限 " + HAND_LIMIT + "）", Map.of());
        }
        checkVictory(p);
    }

    private void checkVictory(Player p) {
        if (phase != Phase.TURN) return;
        // 激活支配卡后移走计分标记：不再靠 30 声望获胜，只走支配胜利条件
        if (p.dominanceKey() != null) return;
        if (p.vp() >= VICTORY_TARGET) finish(p.seatNo(), "达到 " + VICTORY_TARGET + " 声望");
    }

    /** 支配胜利：激活支配卡后，黎明检查控制条件 */
    private boolean checkDominance(Player p) {
        if (p.dominanceKey() == null || phase != Phase.TURN) return false;
        boolean win = false;
        String suit = p.dominanceSuit();
        if ("BIRD".equals(suit)) {
            // 对角两处：白鼠原 c1 + 火狐坡 c12
            win = rulerOf("c1") == p.seatNo() && rulerOf("c12") == p.seatNo();
        } else {
            int n = 0;
            RootBoard.Suit target = RootBoard.Suit.of(suit);
            for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
                if (c.suit() == target && rulerOf(c.id()) == p.seatNo()) n++;
            }
            win = n >= 3;
        }
        if (win) finish(p.seatNo(), "支配卡达成（" + suit + "）");
        return win;
    }

    private void finish(int winnerSeatNo, String reason) {
        this.phase = Phase.FINISHED;
        this.winnerSeatNo = winnerSeatNo;
        Player w = players.get(winnerSeatNo);
        addEvent("GAME_OVER", w.name + " 获胜（" + reason + "）！",
            Map.of("seatNo", winnerSeatNo, "name", w.name(), "reason", reason));
    }

    private void addEvent(String code, String message, Map<String, Object> data) {
        events.add(new Event(++eventSeq, code, message, data == null ? Map.of() : data));
        if (events.size() > 60) events.subList(0, events.size() - 60).clear();
    }

    // ---- 快照 ----

    public List<Ranking> rankings() {
        List<Player> sorted = new ArrayList<>(players.values());
        sorted.sort(Comparator.comparingInt(Player::vp).thenComparingInt(Player::seatNo).reversed());
        List<Ranking> out = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            Player p = sorted.get(i);
            out.add(new Ranking(p.seatNo(), p.name(), p.faction().getName(), p.vp(), i + 1));
        }
        return out;
    }

    public RootSnapshotVO snapshot(String viewerName,
                                   java.util.function.Predicate<String> online,
                                   java.util.function.Predicate<String> afk) {
        List<RootSnapshotVO.PlayerVO> vos = new ArrayList<>();
        for (Player p : players.values()) {
            vos.add(new RootSnapshotVO.PlayerVO(
                p.seatNo(), p.faction().name(), p.faction().getName(), p.faction().getColor(),
                p.name(), online.test(p.name()), afk.test(p.name()),
                p.vp(), p.cards(), onBoardWarriors(p.seatNo()), onBoardBuildings(p.seatNo()),
                onBoardTokens(p.seatNo()), scoreDetail(p)));
        }
        List<RootSnapshotVO.ClearingVO> clearingVOs = new ArrayList<>();
        for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
            List<RootSnapshotVO.PieceVO> pieces = new ArrayList<>();
            Map<Integer, PieceStack> at = board.get(c.id());
            if (at != null) {
                for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
                    PieceStack s = e.getValue();
                    if (s.warriors > 0) pieces.add(new RootSnapshotVO.PieceVO(e.getKey(), "WARRIOR", s.warriors));
                    if (s.buildings > 0) pieces.add(new RootSnapshotVO.PieceVO(e.getKey(), "BUILDING", s.buildings));
                    if (s.tokens > 0) {
                        pieces.add(new RootSnapshotVO.PieceVO(e.getKey(), e.getKey() == 0 ? "RUIN" : "TOKEN", s.tokens));
                    }
                }
            }
            clearingVOs.add(new RootSnapshotVO.ClearingVO(c.id(), c.name(), c.suit().name(), c.slots(),
                rulerOf(c.id()), pieces));
        }
        List<RootSnapshotVO.CardVO> handVOs = new ArrayList<>();
        Player viewer = viewerName == null ? null : players.get(seatOf(viewerName));
        if (viewer != null) {
            for (Card c : viewer.hand) {
                handVOs.add(new RootSnapshotVO.CardVO(c.key(), c.suit(), c.name(), c.kind(), c.vp(),
                    "CRAFT".equals(c.kind()) && hasCraftPiece(viewer, c.suit()), imageKey(c)));
            }
        }
        RootSnapshotVO.DominanceVO domVO = null;
        for (Player p : players.values()) {
            if (p.dominanceKey() != null) {
                domVO = new RootSnapshotVO.DominanceVO(p.seatNo(), p.dominanceSuit(), p.dominanceKey(), true);
                break;
            }
        }
        List<RootSnapshotVO.EventVO> eventVOs = new ArrayList<>();
        for (Event e : events) eventVOs.add(new RootSnapshotVO.EventVO(e.seq(), e.code(), e.message(), e.data()));
        List<RootSnapshotVO.RankingVO> rankVOs = new ArrayList<>();
        for (Ranking r : rankings()) {
            rankVOs.add(new RootSnapshotVO.RankingVO(r.seatNo(), r.name(), r.factionName(), r.vp(), r.rankNo()));
        }
        return new RootSnapshotVO(phase.name(), step.name(), round, currentSeatNo, VICTORY_TARGET,
            actionsLeft, new ArrayList<>(stepConfirms), vos, clearingVOs, handVOs, deckCount(), domVO, eventVOs, rankVOs);
    }

    private static String imageKey(Card c) {
        if ("DOMINANCE".equals(c.kind())) {
            return switch (c.suit()) {
                case "RABBIT" -> "card-dominancebunny";
                case "BIRD" -> "card-dominancebird";
                case "FOX" -> "card-dominancefox";
                default -> "card-dominancemouse";
            };
        }
        return switch (c.suit()) {
            case "BIRD" -> "card-armorers";
            case "RABBIT" -> "card-bakesale";
            case "FOX" -> "card-foxfolksteel";
            default -> "card-sword";
        };
    }

    private static String scoreDetail(Player p) {
        return switch (p.faction) {
            case MARQUISE -> "木材 " + p.wood + " · 建筑连锁计分";
            case EYRIE -> "巢穴计分";
            case ALLIANCE -> "基地×2 + 同情/3";
            case VAGABOND -> "物品 " + p.items + " · 每2件+1";
        };
    }
}
