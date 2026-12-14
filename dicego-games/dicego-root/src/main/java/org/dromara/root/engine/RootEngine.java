package org.dromara.root.engine;

import org.dromara.root.domain.vo.RootSnapshotVO;
import org.dromara.root.enums.RootAction;
import org.dromara.root.enums.RootFaction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.IntSupplier;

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

    public enum Phase { WAITING, SETUP, TURN, FINISHED }

    public enum Step { DAWN, DAY, DUSK }

    public enum ActionResult {
        SUCCESS, NOT_PLAYING, NOT_YOUR_TURN, NO_ACTIONS_LEFT, INVALID_ACTION, PHASE_NOT_DAY,
        GAME_OVER, INVALID_TARGET, NOT_CONTROLLED, NO_SLOTS, NO_RESOURCE, NO_CARD,
        /** 联盟进入戒严清空地时民意牌不足 */
        NO_SUPPORTER
    }

    /** 黎明/夜晚确认结果：只有全员确认才推进到白天或下一回合 */
    public enum ConfirmResult { SUCCESS, NOT_ALLOWED, NOT_PLAYER, ALREADY_CONFIRMED }

    /** 开局布置阶段：自动步骤在上一选择成功后由引擎连续推进 */
    public enum SetupStage {
        CAT_KEEP, CAT_BUILDINGS, EYRIE_NEST, CAT_WARRIORS, EYRIE_LEADER,
        ALLIANCE_SUPPORTERS, VAGABOND_IDENTITY, VAGABOND_PLACE, DRAW_HANDS, NONE
    }

    public enum SetupResult {
        SUCCESS, NOT_SETUP, NOT_ACTOR, INVALID_STAGE, INVALID_CHOICE,
        NOT_CORNER, NOT_ADJACENT, SLOT_TAKEN, DUPLICATE, NOT_ALLOWED
    }

    /** 玩家在 SETUP 阶段提交的一次选择；不同阶段只读取相关字段 */
    public record SetupChoice(
        String clearingId,
        String buildingType,
        String leaderKey,
        String vagabondKey,
        List<String> supporterSuits
    ) {
        public static final SetupChoice NONE = new SetupChoice(null, null, null, null, List.of());
    }

    /**
     * 行动参数：不同行动按需取用，WS 层从 payload 解析。
     *
     * <p>MOVE 用 {@code pieces} 指定一次移动的棋子组合，键为 WARRIOR / TOKEN / BUILDING，
     * 也可用 BUILDING:WORKSHOP 指定建筑子类型；未指定时按 count 移动士兵，count 为 0 则移动全部士兵。
     */
    public record ActionParams(
        Integer targetSeatNo,
        String clearingId,
        String targetClearingId,
        String cardKey,
        int count,
        Map<String, Integer> pieces
    ) {
        public ActionParams(Integer targetSeatNo, String clearingId, String targetClearingId,
                            String cardKey, int count) {
            this(targetSeatNo, clearingId, targetClearingId, cardKey, count, Map.of());
        }

        public static final ActionParams NONE =
            new ActionParams(null, null, null, null, 0, Map.of());
    }

    /** 一次行军的最终搬运清单：先完整校验，再统一改棋盘，避免部分移动 */
    private record MovePlan(int warriors, int tokens, Map<String, Integer> buildings) {
        int total() {
            int n = warriors + tokens;
            for (int v : buildings.values()) n += v;
            return n;
        }
    }

    public record Event(long seq, String code, String message, Map<String, Object> data) {
    }

    public record Ranking(int seatNo, String name, String factionName, int vp, int rankNo) {
    }

    /**
     * 一场战斗的骰子与伤害明细，供事件日志与测试核对。
     *
     * @param dice            两枚 d12 的点数，各为 0~3（官方骰面 0/0/0/1/1/1/2/2/2/3/3/3）
     * @param attackerRoll    攻击方取用的点数（通常取高；防守方为联盟时取低）
     * @param defenderRoll    防守方取用的点数（通常取低；联盟防守时取高）
     * @param guerrilla       是否触发森林联盟「游击战」换骰
     * @param attackerHits    攻击方实际移除的敌方棋子数
     * @param defenderHits    防守方实际移除的攻击方棋子数
     */
    public record BattleRoll(int die1, int die2, int attackerRoll, int defenderRoll,
                             boolean guerrilla, int attackerHits, int defenderHits) {
    }

    /** 卡牌：suit 为 BIRD/RABBIT/FOX/MOUSE，kind 为 CRAFT/DOMINANCE/AMBUSH */
    public static class Card {
        private final String key;
        private final String suit;
        private final String name;
        private final String kind;
        private final int vp;
        private final int craftCost;
        private final String imageKey;
        private final String effect;

        Card(RootCardCatalog.CardDef def) {
            this.key = def.key();
            this.suit = def.suit();
            this.name = def.nameZh();
            this.kind = def.kind();
            this.vp = def.vp();
            this.craftCost = def.craftCost();
            this.imageKey = def.key();
            this.effect = def.effect();
        }

        public String key() { return key; }
        public String suit() { return suit; }
        public String name() { return name; }
        public String kind() { return kind; }
        public int vp() { return vp; }
        public int craftCost() { return craftCost; }
        public String imageKey() { return imageKey; }
        public String effect() { return effect; }
    }

    /** 某玩家在某清空地上的棋子堆 */
    public static class PieceStack {
        int warriors;
        int buildings;
        int tokens;
        /** 建筑子类型 → 数量；buildings 为本 map 的合计，保证拆建筑时口径一致 */
        final Map<String, Integer> buildingTypes = new LinkedHashMap<>();

        int total() { return warriors + buildings + tokens; }

        void addBuilding(String type) {
            buildingTypes.merge(type, 1, Integer::sum);
            buildings++;
        }

        void removeAnyBuilding() {
            if (buildings <= 0 || buildingTypes.isEmpty()) {
                buildings = Math.max(0, buildings - 1);
                return;
            }
            String first = buildingTypes.keySet().iterator().next();
            int left = buildingTypes.get(first) - 1;
            if (left <= 0) buildingTypes.remove(first);
            else buildingTypes.put(first, left);
            buildings--;
        }

        int countBuilding(String type) {
            return buildingTypes.getOrDefault(type, 0);
        }
    }

    /** 玩家对局态 */
    public static class Player {
        private final int seatNo;
        private final String name;
        private final RootFaction faction;
        private final List<Card> hand = new ArrayList<>();
        private int vp;
        private int wood;
        private int items;
        // 布置阶段不扣储备：12 名猫兵已上场，reserve 仅约束后续 PLACE
        private int reserveWarriors = 10;
        private String dominanceKey;
        private String dominanceSuit;

        // SETUP 私有数据
        private final List<Card> supporters = new ArrayList<>();
        private final List<String> itemKeys = new ArrayList<>();
        private final List<Card> quests = new ArrayList<>();
        private String leaderKey;
        private final Map<String, Integer> decreeMinisters = new LinkedHashMap<>();
        private String vagabondKey;
        private String keepClearing;
        private final List<String> builtClearings = new ArrayList<>();

        Player(int seatNo, String name, RootFaction faction) {
            this.seatNo = seatNo;
            this.name = name;
            this.faction = faction;
            this.vp = 0;
            this.wood = faction == RootFaction.MARQUISE ? 3 : 0;
            this.items = 0;
        }

        public int seatNo() { return seatNo; }
        public String name() { return name; }
        public RootFaction faction() { return faction; }
        public int vp() { return vp; }
        public int cards() { return hand.size(); }
        public String dominanceKey() { return dominanceKey; }
        public String dominanceSuit() { return dominanceSuit; }
        public String leaderKey() { return leaderKey; }
        public String vagabondKey() { return vagabondKey; }
        public List<Card> supporters() { return supporters; }
        public List<Card> quests() { return quests; }
        public List<String> itemKeys() { return itemKeys; }
        public Map<String, Integer> decreeMinisters() { return decreeMinisters; }
        public String keepClearing() { return keepClearing; }
        public List<String> builtClearings() { return builtClearings; }
    }

    private final Random random;
    /** 战斗骰来源；生产环境用 random，测试可注入固定序列 */
    private final IntSupplier battleDice;
    private final List<Card> deck = new ArrayList<>();
    private int drawPtr;
    private final Map<Integer, Player> players = new LinkedHashMap<>();
    /** clearingId → (seatNo → 棋子堆)，seatNo=0 表示遗迹 RUIN */
    private final Map<String, Map<Integer, PieceStack>> board = new LinkedHashMap<>();
    private final List<Event> events = new ArrayList<>();

    private volatile Phase phase = Phase.WAITING;
    private volatile Step step = Step.DAWN;
    private volatile SetupStage setupStage = SetupStage.NONE;
    private volatile String nestClearing;
    private volatile int round = 1;
    private volatile int currentSeatNo = 0;
    private volatile int actionsLeft = 0;
    /** 当前黎明/夜晚已确认的座位；进入白天时清空 */
    private final Set<Integer> stepConfirms = new LinkedHashSet<>();
    private volatile int winnerSeatNo = 0;
    private volatile long eventSeq = 0;
    private volatile BattleRoll lastBattle;

    public RootEngine(long seed) {
        this.random = new Random(seed);
        this.battleDice = () -> random.nextInt(4);
        initDeck();
    }

    /** 测试专用：注入固定骰面（0~3），用于验证战斗模型的可重复用例 */
    RootEngine(long seed, IntSupplier battleDice) {
        this.random = new Random(seed);
        this.battleDice = battleDice;
        initDeck();
    }

    public BattleRoll lastBattle() { return lastBattle; }

    // ---- 初始化 ----

    private void initDeck() {
        for (RootCardCatalog.CardDef def : RootCardCatalog.BASE_DECK) {
            for (int i = 0; i < def.copies(); i++) {
                deck.add(new Card(def));
            }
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
     * 开局：只建玩家、洗牌与地图，进入 SETUP。座位号与派系一一对应，真实座位号保留。
     */
    public void startGame(Map<Integer, String> seats) {
        players.clear();
        events.clear();
        board.clear();
        drawPtr = 0;
        nestClearing = null;
        List<Integer> sorted = new ArrayList<>(seats.keySet());
        sorted.sort(Integer::compareTo);
        for (Integer seatNo : sorted) {
            String name = seats.get(seatNo);
            RootFaction faction = RootFaction.ofSeat(seatNo);
            if (name == null || faction == null) continue;
            players.put(seatNo, new Player(seatNo, name, faction));
        }
        initBoard();
        this.phase = Phase.SETUP;
        this.setupStage = SetupStage.CAT_KEEP;
        this.round = 1;
        this.currentSeatNo = players.isEmpty() ? 0 : players.keySet().iterator().next();
        this.actionsLeft = 0;
        this.step = Step.DAWN;
        this.winnerSeatNo = 0;
        stepConfirms.clear();
        addEvent("GAME_START", "开局布置：按猫 → 鹰 → 联盟 → 游侠依次完成", Map.of());
        advanceSetup();
    }

    /** 兼容重载：按 1..N 建立玩家 */
    public void startGame(List<String> seatOrder) {
        Map<Integer, String> seats = new LinkedHashMap<>();
        for (int i = 0; i < seatOrder.size(); i++) seats.put(i + 1, seatOrder.get(i));
        startGame(seats);
    }

    private void initBoard() {
        for (RootBoard.Clearing c : RootBoard.CLEARINGS) board.put(c.id(), new LinkedHashMap<>());
        // 遗迹：由 RootBoard 的 ruin 标记驱动（线稿中的菱形）
        for (String id : RootBoard.ruins()) {
            stack(id, 0).tokens++;
        }
    }

    private boolean hasFaction(RootFaction faction) {
        for (Player p : players.values()) if (p.faction == faction) return true;
        return false;
    }

    private Player factionPlayer(RootFaction faction) {
        for (Player p : players.values()) if (p.faction == faction) return p;
        return null;
    }

    public SetupStage setupStage() {
        return setupStage;
    }

    /** 当前应由哪个座位做布置选择；0 表示自动步骤或无需选择 */
    public int setupActorSeatNo() {
        return switch (setupStage) {
            case CAT_KEEP, CAT_BUILDINGS -> seatOfFaction(RootFaction.MARQUISE);
            case EYRIE_NEST -> hasFaction(RootFaction.EYRIE) && !hasFaction(RootFaction.MARQUISE)
                ? seatOfFaction(RootFaction.EYRIE) : 0;
            case EYRIE_LEADER -> seatOfFaction(RootFaction.EYRIE);
            case VAGABOND_IDENTITY, VAGABOND_PLACE -> seatOfFaction(RootFaction.VAGABOND);
            default -> 0;
        };
    }

    private int seatOfFaction(RootFaction faction) {
        Player p = factionPlayer(faction);
        return p == null ? 0 : p.seatNo();
    }

    /** 处理 SETUP 的自动步骤，停在需要玩家选择的阶段 */
    private void advanceSetup() {
        while (phase == Phase.SETUP && setupStage != SetupStage.NONE) {
            switch (setupStage) {
                case CAT_KEEP -> {
                    if (!hasFaction(RootFaction.MARQUISE)) setupStage = SetupStage.EYRIE_NEST;
                    else return;
                }
                case CAT_BUILDINGS -> {
                    return;
                }
                case EYRIE_NEST -> {
                    if (!hasFaction(RootFaction.EYRIE)) {
                        setupStage = SetupStage.CAT_WARRIORS;
                    } else if (hasFaction(RootFaction.MARQUISE)) {
                        Player cat = factionPlayer(RootFaction.MARQUISE);
                        placeNest(RootBoard.oppositeCorner(cat.keepClearing));
                        setupStage = SetupStage.CAT_WARRIORS;
                    } else {
                        return;
                    }
                }
                case CAT_WARRIORS -> {
                    placeCatWarriors();
                    setupStage = SetupStage.EYRIE_LEADER;
                }
                case EYRIE_LEADER -> {
                    if (!hasFaction(RootFaction.EYRIE)) setupStage = SetupStage.ALLIANCE_SUPPORTERS;
                    else return;
                }
                case ALLIANCE_SUPPORTERS -> {
                    drawSupporters();
                    setupStage = SetupStage.VAGABOND_IDENTITY;
                }
                case VAGABOND_IDENTITY -> {
                    if (!hasFaction(RootFaction.VAGABOND)) setupStage = SetupStage.DRAW_HANDS;
                    else return;
                }
                case VAGABOND_PLACE -> {
                    return;
                }
                case DRAW_HANDS -> finishSetup();
                case NONE -> {
                }
            }
        }
    }

    private void placeNest(String clearingId) {
        Player eyrie = factionPlayer(RootFaction.EYRIE);
        if (eyrie == null || clearingId == null) return;
        this.nestClearing = clearingId;
        stack(clearingId, eyrie.seatNo()).addBuilding("NEST");
        // 保留旧实现/官方口径：鹰巢同时驻扎 3 名士兵，否则首回合无法行军
        stack(clearingId, eyrie.seatNo()).warriors += 3;
        addEvent("SETUP_NEST", eyrie.name + " 在" + RootBoard.clearing(clearingId).name() + "布置鸟巢与 3 名士兵",
            Map.of("clearing", clearingId));
    }

    /** 除鸟巢所在格外，其余每处清空地各 1 猫兵 */
    private void placeCatWarriors() {
        Player cat = factionPlayer(RootFaction.MARQUISE);
        if (cat == null) return;
        for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
            if (c.id().equals(nestClearing)) continue;
            stack(c.id(), cat.seatNo()).warriors++;
        }
        addEvent("SETUP_WARRIORS", cat.name + " 在除鸟巢外的 " + (RootBoard.CLEARINGS.size() - 1) + " 处清空地各布置 1 名士兵",
            Map.of("count", RootBoard.CLEARINGS.size() - 1));
    }

    private void drawSupporters() {
        Player alliance = factionPlayer(RootFaction.ALLIANCE);
        if (alliance == null) return;
        for (int i = 0; i < 3; i++) {
            Card c = draw();
            if (c != null) alliance.supporters().add(c);
        }
        addEvent("SETUP_SUPPORTERS", alliance.name + " 摸 3 张牌进入民意牌堆", Map.of());
    }

    private void finishSetup() {
        for (Player p : players.values()) {
            for (int i = 0; i < 3; i++) {
                Card c = draw();
                if (c != null) p.hand.add(c);
            }
        }
        this.phase = Phase.TURN;
        this.setupStage = SetupStage.NONE;
        this.step = Step.DAWN;
        this.currentSeatNo = players.isEmpty() ? 0 : players.keySet().iterator().next();
        this.actionsLeft = ACTIONS_PER_TURN;
        addEvent("SETUP_COMPLETE", "布置完成：每人 3 张起手牌，开始第一轮", Map.of());
        if (!players.isEmpty()) {
            addEvent("PHASE_DAWN", "黎明：" + players.get(currentSeatNo).name + " 自动结算派系效果",
                Map.of("seatNo", currentSeatNo));
            runDawn(players.get(currentSeatNo));
            // 黎明自动推进到白天，无需玩家确认
            enterDay();
        }
    }

    /** 玩家提交一次布置选择；校验全部通过后才修改状态 */
    public synchronized SetupResult setupChoice(String playerName, SetupChoice raw) {
        if (phase != Phase.SETUP) return SetupResult.NOT_SETUP;
        int actor = setupActorSeatNo();
        if (actor == 0) return SetupResult.INVALID_STAGE;
        Player self = players.get(seatOf(playerName));
        if (self == null || self.seatNo() != actor) return SetupResult.NOT_ACTOR;
        SetupChoice choice = raw == null ? SetupChoice.NONE : raw;
        String clearingId = choice.clearingId();

        switch (setupStage) {
            case CAT_KEEP -> {
                if (!RootBoard.isCorner(clearingId)) return SetupResult.NOT_CORNER;
                self.keepClearing = clearingId;
                stack(clearingId, self.seatNo()).addBuilding("KEEP");
                addEvent("SETUP_KEEP", self.name + " 在" + RootBoard.clearing(clearingId).name() + "建造城堡",
                    Map.of("clearing", clearingId));
                setupStage = SetupStage.CAT_BUILDINGS;
            }
            case CAT_BUILDINGS -> {
                String expected = RootCatalog.BUILDING_TYPES.get(self.builtClearings().size());
                if (expected == null || !expected.equals(choice.buildingType())) return SetupResult.INVALID_CHOICE;
                if (self.keepClearing() == null || !RootBoard.adjacent(self.keepClearing(), clearingId)) {
                    return SetupResult.NOT_ADJACENT;
                }
                if (self.builtClearings().contains(clearingId)) return SetupResult.DUPLICATE;
                if (buildingCount(clearingId) >= RootBoard.clearing(clearingId).slots()) return SetupResult.SLOT_TAKEN;
                stack(clearingId, self.seatNo()).addBuilding(expected);
                self.builtClearings().add(clearingId);
                addEvent("SETUP_BUILDING", self.name + " 在" + RootBoard.clearing(clearingId).name()
                    + "布置" + RootCatalog.BUILDING_LABELS.get(expected), Map.of("clearing", clearingId, "building", expected));
                if (self.builtClearings().size() >= RootCatalog.BUILDING_TYPES.size()) {
                    setupStage = SetupStage.EYRIE_NEST;
                }
            }
            case EYRIE_NEST -> {
                if (!RootBoard.isCorner(clearingId)) return SetupResult.NOT_CORNER;
                if (buildingCount(clearingId) > 0) return SetupResult.SLOT_TAKEN;
                placeNest(clearingId);
                setupStage = SetupStage.CAT_WARRIORS;
            }
            case EYRIE_LEADER -> {
                RootCatalog.LeaderDef leader = RootCatalog.leader(choice.leaderKey());
                if (leader == null) return SetupResult.INVALID_CHOICE;
                self.leaderKey = leader.key();
                self.decreeMinisters().putAll(leader.ministers());
                addEvent("SETUP_LEADER", self.name + " 选择领袖「" + leader.label() + "」", Map.of("leader", leader.key()));
                setupStage = SetupStage.ALLIANCE_SUPPORTERS;
            }
            case VAGABOND_IDENTITY -> {
                RootCatalog.VagabondDef def = RootCatalog.vagabond(choice.vagabondKey());
                if (def == null) return SetupResult.INVALID_CHOICE;
                self.vagabondKey = def.key();
                self.itemKeys().addAll(def.items());
                self.items = self.itemKeys().size();
                for (int i = 0; i < def.questCount(); i++) {
                    Card q = draw();
                    if (q != null) self.quests().add(q);
                }
                addEvent("SETUP_VAGABOND", self.name + " 选择身份「" + def.label() + "」，领取道具与任务卡",
                    Map.of("vagabond", def.key()));
                setupStage = SetupStage.VAGABOND_PLACE;
            }
            case VAGABOND_PLACE -> {
                if (clearingId == null || RootBoard.clearing(clearingId) == null) return SetupResult.INVALID_CHOICE;
                stack(clearingId, self.seatNo()).warriors++;
                addEvent("SETUP_VAGABOND_PLACE", self.name + " 在" + RootBoard.clearing(clearingId).name() + "安置游侠",
                    Map.of("clearing", clearingId));
                setupStage = SetupStage.DRAW_HANDS;
            }
            default -> {
                return SetupResult.INVALID_STAGE;
            }
        }
        advanceSetup();
        return SetupResult.SUCCESS;
    }

    private RootSnapshotVO.SetupVO setupVO() {
        if (phase != Phase.SETUP) return null;
        List<String> clearings = new ArrayList<>();
        List<String> buildings = new ArrayList<>();
        List<RootSnapshotVO.OptionVO> leaders = new ArrayList<>();
        List<RootSnapshotVO.OptionVO> vagabonds = new ArrayList<>();
        String hint = "等待其他玩家完成布置";
        switch (setupStage) {
            case CAT_KEEP -> {
                clearings.addAll(RootBoard.CORNER_IDS);
                hint = "猫侯爵：选择一处角落清空地建造城堡";
            }
            case CAT_BUILDINGS -> {
                Player cat = factionPlayer(RootFaction.MARQUISE);
                if (cat != null && cat.keepClearing() != null) {
                    for (String id : RootBoard.neighbors(cat.keepClearing())) {
                        if (!cat.builtClearings().contains(id)) clearings.add(id);
                    }
                    buildings.addAll(RootCatalog.BUILDING_TYPES.subList(
                        Math.min(cat.builtClearings().size(), RootCatalog.BUILDING_TYPES.size()),
                        RootCatalog.BUILDING_TYPES.size()));
                }
                hint = "猫侯爵：选择一座建筑，再点选城堡相邻的清空地";
            }
            case EYRIE_NEST -> {
                clearings.addAll(RootBoard.CORNER_IDS);
                hint = "鹰王朝：本局无猫侯爵，请任选一处角落建造鸟巢";
            }
            case EYRIE_LEADER -> {
                for (RootCatalog.LeaderDef def : RootCatalog.LEADERS) {
                    leaders.add(new RootSnapshotVO.OptionVO(def.key(), def.label(), def.detail()));
                }
                hint = "鹰王朝：选择领袖，大臣自动放置到对应法令轨";
            }
            case VAGABOND_IDENTITY -> {
                for (RootCatalog.VagabondDef def : RootCatalog.VAGABONDS) {
                    vagabonds.add(new RootSnapshotVO.OptionVO(def.key(), def.label(), def.detail()));
                }
                hint = "神秘游侠：选择身份，领取道具与任务卡";
            }
            case VAGABOND_PLACE -> {
                for (RootBoard.Clearing c : RootBoard.CLEARINGS) clearings.add(c.id());
                hint = "神秘游侠：任意选择一处清空地安置";
            }
            default -> {
            }
        }
        return new RootSnapshotVO.SetupVO(setupStage.name(), setupActorSeatNo(), hint,
            clearings, buildings, leaders, vagabonds);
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

    /**
     * 官方统治计分：士兵与建筑各 1 分；标记（含猫城堡、联盟同情）与游侠棋子不计。
     * 猫城堡以 KEEP 子类型落在场上，统计时必须剔除，否则会凭空多 1 分。
     */
    public int ruleScore(Player p, String clearingId) {
        if (p == null || p.faction == RootFaction.VAGABOND) return 0;
        PieceStack s = peek(clearingId, p.seatNo());
        if (s == null) return 0;
        int score = s.warriors + s.buildings;
        if (p.faction == RootFaction.MARQUISE) score -= s.countBuilding("KEEP");
        return Math.max(0, score);
    }

    /** 按座位号取统治分，便于测试与快照调用 */
    public int ruleScore(int seatNo, String clearingId) {
        return ruleScore(players.get(seatNo), clearingId);
    }

    /** 统治判定：计分严格高于其他所有派系者；并列或全 0 则无人统治（0） */
    public int rulerOf(String clearingId) {
        Map<Integer, PieceStack> at = board.get(clearingId);
        if (at == null) return 0;
        int best = 0, bestScore = 0;
        boolean tie = false;
        for (Integer seatNo : at.keySet()) {
            if (seatNo == 0) continue;
            int score = ruleScore(players.get(seatNo), clearingId);
            if (score > bestScore) {
                bestScore = score;
                best = seatNo;
                tie = false;
            } else if (score == bestScore && score > 0) {
                tie = true;
            }
        }
        return tie ? 0 : best;
    }

    /** 各派系在该清空地的统治分；仅返回场上有棋子的派系 */
    public List<RootSnapshotVO.RuleScoreVO> ruleScores(String clearingId) {
        Map<Integer, PieceStack> at = board.get(clearingId);
        if (at == null) return List.of();
        List<RootSnapshotVO.RuleScoreVO> out = new ArrayList<>();
        for (Integer seatNo : at.keySet()) {
            if (seatNo == 0) continue;
            out.add(new RootSnapshotVO.RuleScoreVO(seatNo, ruleScore(players.get(seatNo), clearingId)));
        }
        return out;
    }

    /** 某清空地的建筑子类型统计（跨派系合并），用于面板展示与槽位校验 */
    public Map<String, Integer> buildingCountsAt(String clearingId) {
        Map<String, Integer> out = new LinkedHashMap<>();
        Map<Integer, PieceStack> at = board.get(clearingId);
        if (at == null) return out;
        for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
            if (e.getKey() == 0) continue;
            for (Map.Entry<String, Integer> b : e.getValue().buildingTypes.entrySet()) {
                // 城堡是标记，官方不计入建筑统计与统治
                if ("KEEP".equals(b.getKey())) continue;
                out.merge(b.getKey(), b.getValue(), Integer::sum);
            }
        }
        return out;
    }

    /** 某派系全场按建筑子类型的统计 */
    public Map<String, Integer> buildingTypes(int seatNo) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map<Integer, PieceStack> at : board.values()) {
            PieceStack s = at.get(seatNo);
            if (s == null) continue;
            for (Map.Entry<String, Integer> b : s.buildingTypes.entrySet()) {
                out.merge(b.getKey(), b.getValue(), Integer::sum);
            }
        }
        return out;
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

    /**
     * 某派系在某清空地可激活的制作件：猫=工坊，鹰=巢穴，联盟=同情（基地不算）。
     * 游侠用物品制作，物品不在棋盘上，因此按件数直接返回。
     */
    public int craftPiecesAt(Player p, String clearingId) {
        if (p == null) return 0;
        if (p.faction == RootFaction.VAGABOND) return p.items;
        PieceStack s = peek(clearingId, p.seatNo());
        if (s == null) return 0;
        return switch (p.faction) {
            case MARQUISE -> s.countBuilding("WORKSHOP");
            case EYRIE -> s.countBuilding("NEST");
            case ALLIANCE -> s.tokens;
            default -> 0;
        };
    }

    /** 按花色统计某派系的可用制作件；BIRD 为万能，等于三种花色合计 */
    public Map<String, Integer> craftPieces(int seatNo) {
        Map<String, Integer> out = new LinkedHashMap<>();
        Player p = players.get(seatNo);
        if (p == null) return out;
        List<String> suits = List.of("MOUSE", "RABBIT", "FOX");
        if (p.faction == RootFaction.VAGABOND) {
            for (String suit : suits) out.put(suit, p.items);
            out.put("BIRD", p.items);
            return out;
        }
        for (String suit : suits) {
            int n = 0;
            for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
                if (c.suit().name().equals(suit)) n += craftPiecesAt(p, c.id());
            }
            out.put(suit, n);
        }
        int wild = 0;
        for (String suit : suits) wild += out.get(suit);
        out.put("BIRD", wild);
        return out;
    }

    /** 制作费用校验入口：鸟卡可用任意花色的制作件 */
    private int craftPieceCount(Player p, String suit) {
        Map<String, Integer> pieces = craftPieces(p.seatNo());
        return pieces.getOrDefault("BIRD".equals(suit) ? "BIRD" : suit, 0);
    }

    private boolean hasCraftPiece(Player p, Card card) {
        return craftPieceCount(p, card.suit()) >= card.craftCost();
    }

    /** 结算制作卡的机器可读效果；制作本身已把手牌移除 */
    private void applyCraftEffect(Player self, Card card, Map<String, Object> data) {
        String effect = card.effect() == null ? "" : card.effect();
        String[] parts = effect.split(":");
        switch (parts[0]) {
            case "SCORE" -> {
                int n = Integer.parseInt(parts[1]);
                self.vp += n;
                data.put("vp", n);
            }
            case "ITEM" -> {
                self.items++;
                data.put("item", parts[1]);
            }
            case "DRAW" -> {
                int n = Integer.parseInt(parts[1]);
                int got = 0;
                for (int i = 0; i < n; i++) {
                    Card c = draw();
                    if (c != null) {
                        self.hand.add(c);
                        got++;
                    }
                }
                data.put("drawn", got);
            }
            case "REMOVE_SUIT" -> {
                int buildings = 0;
                int tokens = 0;
                for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
                    if (!c.suit().name().equals(parts[1])) continue;
                    Map<Integer, PieceStack> at = board.get(c.id());
                    if (at == null) continue;
                    for (Map.Entry<Integer, PieceStack> e : new LinkedHashMap<>(at).entrySet()) {
                        if (e.getKey() == self.seatNo()) continue;
                        PieceStack s = e.getValue();
                        buildings += s.buildings;
                        tokens += s.tokens;
                        s.buildings = 0;
                        s.buildingTypes.clear();
                        s.tokens = 0;
                        s.warriors = 0;
                    }
                }
                int gained = buildings + tokens;
                self.vp += gained;
                data.put("removed", gained);
                data.put("vp", gained);
            }
            case "SCORE_PER_CLEARING" -> {
                int ruled = 0;
                for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
                    if (rulerOf(c.id()) == self.seatNo()) ruled++;
                }
                self.vp += ruled;
                data.put("vp", ruled);
            }
            default -> data.put("effect", effect);
        }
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
                if (card == null || !"CRAFT".equals(card.kind())) return ActionResult.NO_CARD;
                int available = craftPieceCount(self, card.suit());
                if (available < card.craftCost()) {
                    data.put("reason", "NO_CRAFT_PIECE");
                    data.put("need", card.craftCost());
                    data.put("have", available);
                    addEvent("CRAFT_REJECT", "制作「" + card.name + "」需要 " + card.craftCost()
                        + " 个" + card.suit() + "制作件，当前只有 " + available, data);
                    return ActionResult.NO_RESOURCE;
                }
                self.hand.remove(card);
                applyCraftEffect(self, card, data);
                data.put("card", card.name());
                data.put("cost", card.craftCost());
                addEvent("CRAFT", self.name + " 制作「" + card.name + "」（费用 " + card.craftCost() + "）", data);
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
                    // 本作简化：猫开局统治 12 处，联盟可在任意清空地布置同情，否则首回合无处可放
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
                stack(id, seat).addBuilding(self.faction == RootFaction.MARQUISE ? "SAWMILL" : "NEST");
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
                if (src == null) return ActionResult.NO_RESOURCE;
                // 官方行军口径：起点或终点至少一处由己方统治；游侠以自身棋子代替统治
                if (!controlForMove(self, from) && !controlForMove(self, to)) {
                    data.put("reason", "NOT_CONTROLLED");
                    addEvent("MOVE_REJECT", "起点与终点均非己方统治，无法行军", data);
                    return ActionResult.NOT_CONTROLLED;
                }
                MovePlan plan = resolveMovePlan(src, p);
                if (plan == null || plan.total() == 0) {
                    data.put("reason", "NO_PIECES");
                    addEvent("MOVE_REJECT", "起点没有足够的己方棋子可移动", data);
                    return ActionResult.NO_RESOURCE;
                }
                // 联盟戒严在进入敌方重兵区时消耗民意牌，校验通过后才真正搬子
                if (!payMartialLaw(self, to, data)) return ActionResult.NO_SUPPORTER;
                applyMove(self, from, to, plan);

                Map<String, Integer> moved = new LinkedHashMap<>();
                if (plan.warriors() > 0) moved.put("WARRIOR", plan.warriors());
                if (plan.tokens() > 0) moved.put("TOKEN", plan.tokens());
                for (Map.Entry<String, Integer> b : plan.buildings().entrySet()) {
                    moved.put("BUILDING:" + b.getKey(), b.getValue());
                }
                data.put("from", from);
                data.put("to", to);
                data.put("pieces", moved);
                data.put("count", plan.total());
                String describe = moved.entrySet().stream()
                    .map(e -> (e.getKey().startsWith("BUILDING:")
                        ? e.getKey().substring("BUILDING:".length()) : e.getKey()) + "×" + e.getValue())
                    .reduce((a, b) -> a + "、" + b).orElse("");
                addEvent("MOVE", self.name + " 行军 " + RootBoard.clearing(from).name() + " → "
                    + RootBoard.clearing(to).name() + "：" + describe
                    + (Boolean.TRUE.equals(data.get("martialLaw")) ? "（已支付 1 张民意牌）" : ""), data);
            }
            case BATTLE -> {
                ActionResult r = resolveBattle(self, p, data);
                if (r != ActionResult.SUCCESS) return r;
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

    // ---- 行军 ----

    /** 行军控制判定：统治该地即可；游侠没有统治分，用棋子存在代替（敏捷） */
    private boolean controlForMove(Player self, String clearingId) {
        if (rulerOf(clearingId) == self.seatNo()) return true;
        return self.faction == RootFaction.VAGABOND && hasPresence(self, clearingId);
    }

    /** 目标清空地的敌方士兵数，用于联盟戒严判定 */
    private int enemyWarriorsAt(String clearingId, int seatNo) {
        Map<Integer, PieceStack> at = board.get(clearingId);
        if (at == null) return 0;
        int n = 0;
        for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
            if (e.getKey() == 0 || e.getKey() == seatNo) continue;
            n += e.getValue().warriors;
        }
        return n;
    }

    /**
     * 联盟戒严：进入有至少 3 名敌方士兵的清空地，额外支付 1 张民意牌。
     * 优先匹配目标花色，其次鸟牌，最后才用任意民意牌。
     */
    private boolean payMartialLaw(Player self, String clearingId, Map<String, Object> data) {
        if (self.faction != RootFaction.ALLIANCE) return true;
        int enemies = enemyWarriorsAt(clearingId, self.seatNo());
        if (enemies < 3) return true;
        List<Card> supporters = self.supporters();
        if (supporters.isEmpty()) {
            data.put("reason", "NO_SUPPORTER");
            data.put("enemyWarriors", enemies);
            addEvent("MARTIAL_LAW_REJECT", "戒严：" + RootBoard.clearing(clearingId).name()
                + "有 " + enemies + " 名敌方士兵，联盟需支付 1 张民意牌", data);
            return false;
        }
        String suit = RootBoard.clearing(clearingId).suit().name();
        Card chosen = null;
        for (Card c : supporters) {
            if (c.suit().equals(suit)) { chosen = c; break; }
        }
        if (chosen == null) {
            for (Card c : supporters) {
                if ("BIRD".equals(c.suit())) { chosen = c; break; }
            }
        }
        if (chosen == null) chosen = supporters.get(0);
        supporters.remove(chosen);
        data.put("martialLaw", true);
        data.put("martialLawCard", chosen.name());
        data.put("enemyWarriors", enemies);
        addEvent("MARTIAL_LAW", self.name + " 为进入" + RootBoard.clearing(clearingId).name()
            + "的戒严区支付 1 张民意牌「" + chosen.name + "」", data);
        return true;
    }

    /** 解析行军清单：未指定 pieces 时保持旧的 count 行为（默认全部士兵） */
    private MovePlan resolveMovePlan(PieceStack src, ActionParams p) {
        Map<String, Integer> pieces = p.pieces();
        if (pieces == null || pieces.isEmpty()) {
            int n = p.count() <= 0 ? src.warriors : Math.min(p.count(), src.warriors);
            return new MovePlan(n, 0, Map.of());
        }
        int warriors = 0, tokens = 0;
        Map<String, Integer> buildings = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : pieces.entrySet()) {
            String key = e.getKey() == null ? "" : e.getKey().trim().toUpperCase(Locale.ROOT);
            int want = e.getValue() == null ? 0 : e.getValue();
            if (want <= 0) continue;
            switch (key) {
                case "WARRIOR", "WARRIORS" -> warriors = want;
                case "TOKEN", "TOKENS" -> tokens = want;
                case "BUILDING", "BUILDINGS" -> {
                    if (want > src.buildings) return null;
                    int left = want;
                    for (Map.Entry<String, Integer> b : src.buildingTypes.entrySet()) {
                        int take = Math.min(left, b.getValue());
                        buildings.merge(b.getKey(), take, Integer::sum);
                        left -= take;
                        if (left == 0) break;
                    }
                }
                default -> {
                    if (!key.startsWith("BUILDING:")) return null;
                    String subtype = key.substring("BUILDING:".length());
                    if (subtype.isEmpty() || subtype.equals("BUILDING")) return null;
                    if (want > src.countBuilding(subtype)) return null;
                    buildings.merge(subtype, want, Integer::sum);
                }
            }
        }
        if (warriors > src.warriors || tokens > src.tokens) return null;
        return new MovePlan(warriors, tokens, buildings);
    }

    /** 执行已校验的行军清单；城堡被搬走时同步 keepClearing */
    private void applyMove(Player self, String from, String to, MovePlan plan) {
        PieceStack src = stack(from, self.seatNo());
        PieceStack dst = stack(to, self.seatNo());
        src.warriors -= plan.warriors();
        src.tokens -= plan.tokens();
        dst.warriors += plan.warriors();
        dst.tokens += plan.tokens();
        for (Map.Entry<String, Integer> b : plan.buildings().entrySet()) {
            String type = b.getKey();
            int n = Math.min(b.getValue(), src.countBuilding(type));
            for (int i = 0; i < n; i++) {
                int left = src.buildingTypes.get(type) - 1;
                if (left <= 0) src.buildingTypes.remove(type);
                else src.buildingTypes.put(type, left);
                src.buildings--;
                dst.addBuilding(type);
            }
            if ("KEEP".equals(type) && from.equals(self.keepClearing())) self.keepClearing = to;
        }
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
        for (Card c : p.hand) {
            if ("CRAFT".equals(c.kind()) && hasCraftPiece(p, c)) return c;
        }
        return null;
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

    // ---- 战斗模型（官方 d12 + 命中数） ----

    /**
     * 官方战斗骰：d12 的 12 个面为 0/0/0/1/1/1/2/2/2/3/3/3，即等概率 0~3。
     *  attackers 共投两颗：攻击方取高、防守方取低；森林联盟防守时使用游击战换骰。
     */
    private int battleDie() {
        int v = battleDice.getAsInt();
        return v < 0 ? 0 : Math.min(v, 3);
    }

    /** 找到手牌中指定效果标签的卡牌；用于自动使用战斗牌 */
    private Card findEffectCard(Player p, String effect) {
        for (Card c : p.hand) {
            if (effect.equals(c.effect())) return c;
        }
        return null;
    }

    /** 伏击牌可用：AMBUSH_ANY（鸟）任意花色，其余需清空地花色匹配 */
    private Card findAmbush(Player p, String clearingSuit) {
        for (Card c : p.hand) {
            String e = c.effect();
            if (e == null || !e.startsWith("AMBUSH")) continue;
            if ("AMBUSH_ANY".equals(e) || ("AMBUSH_" + clearingSuit).equals(e)) return c;
        }
        return null;
    }

    /**
     * 移除命中：普通派系按 士兵 → 建筑 → 标记 顺序，拆建筑/标记给移除方 +1 VP；
     * 游侠棋子不可移除，每次命中改为失去 1 件物品，物品耗尽则棋子仍然留在场上。
     */
    private int removeHits(Player victim, String clearingId, int hits, Player remover) {
        if (hits <= 0) return 0;
        if (victim.faction == RootFaction.VAGABOND) {
            int removed = 0;
            for (int i = 0; i < hits; i++) {
                if (victim.itemKeys().isEmpty()) break;
                String item = victim.itemKeys().remove(victim.itemKeys().size() - 1);
                victim.items = Math.max(0, victim.items - 1);
                removed++;
            }
            return removed;
        }
        PieceStack s = peek(clearingId, victim.seatNo());
        if (s == null) return 0;
        int removed = 0;
        for (int i = 0; i < hits; i++) {
            if (s.warriors > 0) { s.warriors--; removed++; }
            else if (s.buildings > 0) { s.removeAnyBuilding(); removed++; remover.vp++; }
            else if (s.tokens > 0) { s.tokens--; removed++; remover.vp++; }
            else break;
        }
        return removed;
    }

    /** 战斗完整结算：伏击 → 掷骰 → 额外命中 → 同时移除 → 事件 */
    private ActionResult resolveBattle(Player self, ActionParams p, Map<String, Object> data) {
        String targetId = resolveBattleTarget(self, p);
        if (targetId == null) return ActionResult.INVALID_TARGET;
        Map<Integer, PieceStack> at = board.get(targetId);

        // 防守方：targetSeatNo 优先，否则取该清空地棋子最多的敌对派系
        int defenderSeat = 0;
        int best = -1;
        for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
            int seat = e.getKey();
            if (seat == 0 || seat == self.seatNo()) continue;
            if (p.targetSeatNo() != null && seat != p.targetSeatNo()) continue;
            int n = e.getValue().total();
            if (n > best) { best = n; defenderSeat = seat; }
        }
        if (defenderSeat == 0) return ActionResult.INVALID_TARGET;
        Player defender = players.get(defenderSeat);

        // 攻击方必须在目标清空地有士兵（游侠棋子也以 warriors 计）
        int attackWarriors = self.faction == RootFaction.VAGABOND
            ? (peek(targetId, self.seatNo()) != null ? 1 : 0)
            : (peek(targetId, self.seatNo()) == null ? 0 : peek(targetId, self.seatNo()).warriors);
        if (attackWarriors <= 0) {
            data.put("reason", "NO_WARRIORS_IN_CLEARING");
            addEvent("BATTLE_REJECT", self.name + " 在" + RootBoard.clearing(targetId).name() + "没有士兵可参战", data);
            return ActionResult.NO_RESOURCE;
        }
        PieceStack dstack = peek(targetId, defenderSeat);
        int defendWarriors = defender.faction == RootFaction.VAGABOND ? 1 : dstack.warriors;
        if (dstack.total() <= 0) return ActionResult.INVALID_TARGET;

        String clearingSuit = RootBoard.clearing(targetId).suit().name();
        List<String> usedCards = new ArrayList<>();

        // 1) 伏击：防守方自动打出可用伏击牌，攻击方可打出同花色伏击或侦察队抵消
        int ambushHits = 0;
        Card scout = findEffectCard(self, "IGNORE_AMBUSH");
        Card ambush = findAmbush(defender, clearingSuit);
        if (ambush != null) {
            if (scout != null) {
                self.hand.remove(scout);
                usedCards.add(self.name + " 弃置「侦察队」免疫伏击");
            } else {
                Card foil = findAmbush(self, clearingSuit);
                if (foil != null) {
                    self.hand.remove(foil);
                    usedCards.add(self.name + " 打出「" + foil.name() + "」抵消伏击");
                } else {
                    defender.hand.remove(ambush);
                    ambushHits = 2;
                    usedCards.add(defender.name + " 打出「" + ambush.name() + "」造成 2 点伏击伤害");
                    // 伏击在掷骰前立即生效，先移除攻击方棋子，再决定其掷骰命中上限
                    removeHits(self, targetId, ambushHits, defender);
                    if (self.faction != RootFaction.VAGABOND) {
                        PieceStack after = peek(targetId, self.seatNo());
                        attackWarriors = after == null ? 0 : after.warriors;
                    }
                }
            }
        }

        // 2) 掷两颗 d12：攻高守低；联盟防守时换骰（游击战），联盟进攻仍取高
        int die1 = battleDie(), die2 = battleDie();
        int high = Math.max(die1, die2), low = Math.min(die1, die2);
        boolean guerrilla = defender.faction == RootFaction.ALLIANCE;
        int attackerRoll = guerrilla ? low : high;
        int defenderRoll = guerrilla ? high : low;

        // 3) 掷骰命中：受本场己方士兵数上限约束；防守方无士兵则攻击方 +1 命中
        int attackRolled = Math.min(attackerRoll, attackWarriors);
        int defendRolled = Math.min(defenderRoll, defendWarriors);
        if (defendWarriors <= 0) attackRolled++;

        Card armorers = findEffectCard(self, "IGNORE_DAMAGE");
        if (armorers != null) {
            self.hand.remove(armorers);
            attackRolled = 0;
            usedCards.add(self.name + " 弃置「甲匠」忽略掷骰伤害");
        }

        // 4) 额外命中：残暴战术（攻+1，守+1VP）、工兵（守+1）
        int attackExtra = 0, defendExtra = 0;
        Card brutal = findEffectCard(self, "BATTLE_EXTRA");
        if (brutal != null) {
            self.hand.remove(brutal);
            attackExtra++;
            defender.vp++;
            usedCards.add(self.name + " 弃置「残暴战术」额外造成 1 点伤害，" + defender.name + " 得 1 声望");
        }
        Card sappers = findEffectCard(defender, "DEFEND_EXTRA");
        if (sappers != null) {
            defender.hand.remove(sappers);
            defendExtra++;
            usedCards.add(defender.name + " 弃置「工兵」额外造成 1 点伤害");
        }
        // 游侠装备：每把剑/弩 +1 额外命中（弓弩耐久本轮暂不追踪）
        if (self.faction == RootFaction.VAGABOND) {
            for (String item : self.itemKeys()) {
                if ("SWORD".equals(item) || "CROSSBOW".equals(item)) attackExtra++;
            }
        }
        if (defender.faction == RootFaction.VAGABOND) {
            for (String item : defender.itemKeys()) {
                if ("SWORD".equals(item) || "CROSSBOW".equals(item)) defendExtra++;
            }
        }

        int attackHits = attackRolled + attackExtra;
        int defendHits = defendRolled + defendExtra;
        int defenseRemoved = removeHits(defender, targetId, attackHits, self);
        int attackRemoved = removeHits(self, targetId, defendHits, defender);

        lastBattle = new BattleRoll(die1, die2, attackerRoll, defenderRoll, guerrilla,
            attackHits + ambushHits, defendHits);

        data.put("dice", List.of(die1, die2));
        data.put("attackerRoll", attackerRoll);
        data.put("defenderRoll", defenderRoll);
        data.put("guerrilla", guerrilla);
        data.put("attackHits", attackHits + ambushHits);
        data.put("defendHits", defendHits);
        data.put("ambushHits", ambushHits);
        data.put("attackerRemoved", attackRemoved);
        data.put("defenderRemoved", defenseRemoved);
        data.put("victim", defender.name());
        if (!usedCards.isEmpty()) data.put("cards", usedCards);

        String outcome = attackHits > defendHits ? "占据上风" : attackHits < defendHits ? "落入下风" : "势均力敌";
        addEvent("BATTLE", self.name + " 在" + RootBoard.clearing(targetId).name() + "攻击 " + defender.name
            + "：骰 " + die1 + "/" + die2 + " → 攻 " + attackerRoll + " 守 " + defenderRoll
            + (guerrilla ? "（游击战换骰）" : "") + "；" + outcome
            + "，造成 " + attackHits + " 伤害、承受 " + defendHits + " 伤害", data);
        checkVictory(self);
        checkVictory(defender);
        return ActionResult.SUCCESS;
    }

    // ---- 回合推进 ----

    /**
     * 结束回合：只在白天允许。先进入夜晚结算，停留在 DUSK 等待全员确认；
     * 确认后切到下一位玩家，黎明自动结算并立即进入白天。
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

    /** 确认当前时段：黎明自动结算无需确认，仅夜晚需所有在场玩家确认，白天无需确认 */
    public synchronized ConfirmResult confirmStep(String playerName) {
        if (phase != Phase.TURN || step != Step.DUSK) return ConfirmResult.NOT_ALLOWED;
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
        // 夜晚确认后切到下一位玩家：黎明自动结算并立即进入白天，无确认环节
        List<Integer> order = new ArrayList<>(players.keySet());
        int idx = order.indexOf(currentSeatNo);
        int next = order.get((idx + 1) % order.size());
        if (next <= currentSeatNo) round++;
        currentSeatNo = next;
        actionsLeft = ACTIONS_PER_TURN;
        step = Step.DAWN;
        addEvent("PHASE_DAWN", "黎明：" + players.get(next).name + " 自动结算派系效果",
            Map.of("seatNo", next));
        runDawn(players.get(next));
        enterDay();
    }

    /** 黎明结算后直接进入白天 */
    private void enterDay() {
        step = Step.DAY;
        addEvent("PHASE_DAY", "白天开始：轮到 " + players.get(currentSeatNo).name
            + " 行动（" + actionsLeft + " 点）", Map.of("seatNo", currentSeatNo));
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
                    if (s != null) sawmills += s.countBuilding("SAWMILL");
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
                        s.addBuilding("BASE");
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
                onBoardTokens(p.seatNo()), scoreDetail(p), p.leaderKey(), p.vagabondKey(),
                p.supporters().size(), craftPieces(p.seatNo())));
        }
        List<RootSnapshotVO.ClearingVO> clearingVOs = new ArrayList<>();
        for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
            List<RootSnapshotVO.PieceVO> pieces = new ArrayList<>();
            Map<Integer, PieceStack> at = board.get(c.id());
            if (at != null) {
                for (Map.Entry<Integer, PieceStack> e : at.entrySet()) {
                    PieceStack s = e.getValue();
                    if (s.warriors > 0) pieces.add(new RootSnapshotVO.PieceVO(e.getKey(), "WARRIOR", s.warriors));
                    for (Map.Entry<String, Integer> b : s.buildingTypes.entrySet()) {
                        pieces.add(new RootSnapshotVO.PieceVO(e.getKey(), "BUILDING", b.getValue(), b.getKey()));
                    }
                    if (s.buildings > 0 && s.buildingTypes.isEmpty()) {
                        pieces.add(new RootSnapshotVO.PieceVO(e.getKey(), "BUILDING", s.buildings));
                    }
                    if (s.tokens > 0) {
                        pieces.add(new RootSnapshotVO.PieceVO(e.getKey(), e.getKey() == 0 ? "RUIN" : "TOKEN", s.tokens));
                    }
                }
            }
            clearingVOs.add(new RootSnapshotVO.ClearingVO(c.id(), c.name(), c.suit().name(), c.slots(),
                rulerOf(c.id()), pieces, ruleScores(c.id()), buildingCountsAt(c.id())));
        }
        List<RootSnapshotVO.CardVO> handVOs = new ArrayList<>();
        List<RootSnapshotVO.CardVO> supporterVOs = new ArrayList<>();
        Player viewer = viewerName == null ? null : players.get(seatOf(viewerName));
        if (viewer != null) {
            for (Card c : viewer.hand) {
                handVOs.add(new RootSnapshotVO.CardVO(c.key(), c.suit(), c.name(), c.kind(), c.vp(),
                    "CRAFT".equals(c.kind()) && hasCraftPiece(viewer, c), c.imageKey(),
                    c.craftCost(), c.effect()));
            }
            for (Card c : viewer.supporters()) {
                supporterVOs.add(new RootSnapshotVO.CardVO(c.key(), c.suit(), c.name(), c.kind(), c.vp(),
                    false, c.imageKey(), c.craftCost(), c.effect()));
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
            actionsLeft, new ArrayList<>(stepConfirms), vos, clearingVOs, handVOs, supporterVOs,
            deckCount(), domVO, setupVO(), eventVOs, rankVOs);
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
