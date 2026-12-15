package org.dromara.mp.engine;

import org.dromara.mp.engine.MPDeck.MPCard;
import org.dromara.mp.engine.MPTiles.Tile;
import org.dromara.mp.engine.MPTiles.TileType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * 大富翁对局状态机（纯逻辑，无 IO、无锁）。并发串行化由 MPRoom 的 synchronized 方法保证。
 *
 * <p>回合流程：ROLL（掷骰移动+落格结算）→ 若落在无主可购地进入 BUY_DECISION（买/放弃）
 * → BUILD（建房/结束回合）。蹲狱玩家在 ROLL 时掷双数出狱，3 次未出则强制付保释金。
 * 付不起钱时自动变现（卖房、半价卖地），仍不足则破产出局、剩余资产转债主。
 *
 * <p><b>信息约定</b>：大富翁无隐藏手牌——现金、地产、建筑、卡堆余量全部公开，
 * 故快照无需按 viewer 个性化（与爆炸猫不同）。机会/命运卡抽到即公开播报文案。
 */
public class MPBoard {

    /** 回合阶段。 */
    public enum Phase { ROLL, BUY_DECISION, BUILD, FINISHED }

    /** 默认最大回合数：达到后按总资产裁决，避免无限对局。 */
    public static final int DEFAULT_MAX_ROUNDS = 30;

    private final List<MPPlayer> players;
    private final MPDeck deck;
    private final long seed;
    private final Random diceRandom;
    private final int maxRounds;

    /** tileIndex -> seatNo（地产所有权）。 */
    private final Map<Integer, Integer> owner = new LinkedHashMap<>();
    private int currentIdx = 0;
    private Phase phase = Phase.ROLL;
    private int round = 1;
    private boolean finished = false;
    private int winnerSeatNo = -1;
    private List<Rank> rankings = List.of();

    /** 买地决策：等待该座位决定购买此格。 */
    private Integer pendingBuyIndex;
    /** 上次骰子与上一动作描述，供前端播报。 */
    private int lastD1;
    private int lastD2;
    private String lastMessage = "";
    /** 破产顺序（seatNo），排名越晚出局越靠前。 */
    private final List<Integer> eliminationOrder = new ArrayList<>();

    /** 玩家状态。houses: tileIndex -> 房屋数(0..4)，5 表示酒店。jailTurns=-1 表示不在狱中。 */
    public static class MPPlayer {
        private final int seatNo;
        private final String name;
        private int cash;
        private int position;
        private final Map<Integer, Integer> houses = new LinkedHashMap<>();
        private int jailTurns = -1;
        private int getOutCards = 0;
        private boolean alive = true;

        public MPPlayer(int seatNo, String name) {
            this.seatNo = seatNo;
            this.name = name;
            this.cash = MPTiles.START_CASH;
            this.position = 0;
        }

        public int getSeatNo() { return seatNo; }
        public String getName() { return name; }
        public int getCash() { return cash; }
        public int getPosition() { return position; }
        public int getJailTurns() { return jailTurns; }
        public int getGetOutCards() { return getOutCards; }
        public boolean isAlive() { return alive; }
        public boolean inJail() { return jailTurns >= 0; }
        public Map<Integer, Integer> houses() { return Map.copyOf(houses); }
        public int housesOf(int tileIndex) { return houses.getOrDefault(tileIndex, 0); }
    }

    private MPBoard(List<MPPlayer> players, MPDeck deck, long seed, int maxRounds) {
        if (players.size() < 2 || players.size() > 8) {
            throw new IllegalArgumentException("大富翁需要 2-8 名玩家");
        }
        this.players = new ArrayList<>(players);
        this.deck = deck;
        this.seed = seed;
        this.diceRandom = new Random(seed ^ 0xD1CEL);
        this.maxRounds = maxRounds;
    }

    /** 标准开局：全员 1500 现金、位于起点。 */
    public static MPBoard deal(Map<Integer, String> seats, long seed) {
        return deal(seats, seed, DEFAULT_MAX_ROUNDS);
    }

    public static MPBoard deal(Map<Integer, String> seats, long seed, int maxRounds) {
        if (seats == null || seats.size() < 2 || seats.size() > 8) {
            throw new IllegalArgumentException("大富翁需要 2-8 名玩家");
        }
        List<MPPlayer> players = new ArrayList<>();
        for (Map.Entry<Integer, String> e : new TreeMap<>(seats).entrySet()) {
            players.add(new MPPlayer(e.getKey(), e.getValue()));
        }
        return new MPBoard(players, new MPDeck(seed), seed, maxRounds);
    }

    // ---- 查询 ----

    public boolean isFinished() { return finished; }
    public long seed() { return seed; }
    public Phase phase() { return phase; }
    public int round() { return round; }
    public int currentSeatNo() { return players.get(currentIdx).getSeatNo(); }
    public Integer pendingBuyIndex() { return pendingBuyIndex; }
    public int lastD1() { return lastD1; }
    public int lastD2() { return lastD2; }
    public String lastMessage() { return lastMessage; }
    public List<Rank> rankings() { return rankings; }
    public int winnerSeatNo() { return winnerSeatNo; }
    public List<MPPlayer> players() { return List.copyOf(players); }
    public Map<Integer, Integer> ownership() { return Map.copyOf(owner); }
    public int ownerOf(int tileIndex) { return owner.getOrDefault(tileIndex, -1); }
    public int chanceSize() { return deck.chanceSize(); }
    public int communitySize() { return deck.communitySize(); }

    public MPPlayer playerOf(int seatNo) {
        for (MPPlayer p : players) if (p.getSeatNo() == seatNo) return p;
        return null;
    }

    public int aliveCount() {
        int n = 0;
        for (MPPlayer p : players) if (p.isAlive()) n++;
        return n;
    }

    /** 玩家总资产：现金 + 地产价 + 建筑投入。 */
    public int netWorth(MPPlayer p) {
        int sum = p.cash;
        for (Map.Entry<Integer, Integer> e : owner.entrySet()) {
            if (e.getValue() != p.seatNo) continue;
            Tile tile = MPTiles.TILES.get(e.getKey());
            sum += tile.price();
            sum += p.houses.getOrDefault(e.getKey(), 0) * tile.buildCost();
        }
        return sum;
    }

    /** 计算某地产应付租金。diceTotal 仅公用事业需要。 */
    public int rentOf(int tileIndex, int diceTotal) {
        Tile tile = MPTiles.TILES.get(tileIndex);
        Integer ownerSeat = owner.get(tileIndex);
        if (ownerSeat == null) return 0;
        MPPlayer ownerPlayer = playerOf(ownerSeat);
        if (ownerPlayer == null || !ownerPlayer.isAlive()) return 0;

        switch (tile.type()) {
            case RAILROAD -> {
                int count = 0;
                for (int idx : MPTiles.RAILROAD_INDICES) {
                    if (Integer.valueOf(ownerSeat).equals(owner.get(idx))) count++;
                }
                return count <= 0 ? 0 : 25 * (1 << (count - 1));
            }
            case UTILITY -> {
                int count = 0;
                for (int idx : MPTiles.UTILITY_INDICES) {
                    if (Integer.valueOf(ownerSeat).equals(owner.get(idx))) count++;
                }
                return count <= 0 ? 0 : diceTotal * (count == 1 ? 4 : 10);
            }
            case PROPERTY -> {
                int base = Math.max(2, tile.price() / 10);
                int houses = ownerPlayer.housesOf(tileIndex);
                if (houses == 0 && !ownsWholeColor(ownerSeat, tile.colorGroup())) return base;
                return switch (houses) {
                    case 0 -> base * 2;
                    case 1 -> base * 5;
                    case 2 -> base * 15;
                    case 3 -> base * 45;
                    case 4 -> base * 70;
                    case 5 -> base * 100;
                    default -> base * 100;
                };
            }
            default -> { return 0; }
        }
    }

    /** 某座位是否集齐该色组所有地产。 */
    public boolean ownsWholeColor(int seatNo, String colorGroup) {
        List<Tile> group = MPTiles.propertiesByColor().get(colorGroup);
        if (group == null || group.isEmpty()) return false;
        for (Tile tile : group) {
            if (!Integer.valueOf(seatNo).equals(owner.get(tile.index()))) return false;
        }
        return true;
    }

    // ---- 动作 ----

    /**
     * 掷骰并移动（ROLL 阶段，当前玩家）。骰子由引擎 seed 生成，客户端无法伪造。
     * 蹲狱玩家：掷双数出狱并按点数移动；3 次未出则强制付保释金后移动。
     */
    public Outcome roll(int seatNo) {
        int d1 = 1 + diceRandom.nextInt(6);
        int d2 = 1 + diceRandom.nextInt(6);
        return rollWith(seatNo, d1, d2);
    }

    /** 测试/复盘：注入固定骰点的掷骰。 */
    public Outcome rollWith(int seatNo, int d1, int d2) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase != Phase.ROLL) return Outcome.rejected("WRONG_PHASE");
        MPPlayer p = playerOf(seatNo);
        if (p == null || !p.isAlive()) return Outcome.rejected("NOT_IN_GAME");
        if (seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");
        if (d1 < 1 || d1 > 6 || d2 < 1 || d2 > 6) return Outcome.rejected("INVALID_DICE");

        lastD1 = d1;
        lastD2 = d2;
        int total = d1 + d2;
        List<String> lines = new ArrayList<>();
        lines.add(p.name + " 掷出 " + d1 + " + " + d2 + " = " + total);

        if (p.inJail()) {
            if (d1 == d2) {
                p.jailTurns = -1;
                lines.add("双数！" + p.name + " 出狱");
            } else {
                p.jailTurns++;
                if (p.jailTurns < MPTiles.MAX_JAIL_TURNS) {
                    lastMessage = String.join("；", lines) + "；未掷出双数，继续蹲狱";
                    phase = Phase.BUILD; // 不能移动，直接进入建设/结束阶段
                    return new Outcome(true, null, event("ROLL", seatNo, lines, 0, true));
                }
                // 第 3 次强制付保释金
                boolean paid = pay(p, MPTiles.JAIL_FINE, null, lines, "保释金");
                if (!paid) {
                    lastMessage = String.join("；", lines);
                    if (checkGameOver(lines)) return new Outcome(true, null, event("ROLL", seatNo, lines, 0, true));
                    phase = Phase.BUILD;
                    return new Outcome(true, null, event("ROLL", seatNo, lines, 0, true));
                }
                p.jailTurns = -1;
                lines.add("三次未出，支付 " + MPTiles.JAIL_FINE + " 保释金出狱");
            }
        }

        int from = p.position;
        int to = (from + total) % 40;
        // 经过起点发工资（若正好停在起点 THEN resolveTile 的 GO 分支发放，避免重复）
        if (from + total >= 40 && to != 0) grant(p, MPTiles.GO_SALARY, lines, "经过起点");
        p.position = to;
        Tile tile = MPTiles.TILES.get(to);
        lines.add("移动到 " + tile.name());

        resolveTile(p, tile, total, lines, 0);
        // 落地结算完成后进入 BUILD（除非 resolveTile 挂起了 BUY_DECISION 或已终局）
        if (phase == Phase.ROLL) phase = Phase.BUILD;

        lastMessage = String.join("；", lines);
        if (checkGameOver(lines)) {
            return new Outcome(true, null, event("ROLL", seatNo, lines, total, true));
        }
        return new Outcome(true, null, event("ROLL", seatNo, lines, total, false));
    }

    /** 结算落格。depth 限制卡片连锁移动的深度，防止死循环。 */
    private void resolveTile(MPPlayer p, Tile tile, int diceTotal, List<String> lines, int depth) {
        if (depth > 5) return;
        switch (tile.type()) {
            case GO -> grant(p, MPTiles.GO_SALARY, lines, "起点工资");
            case FREE_PARKING -> grant(p, MPTiles.FREE_PARKING_BONUS, lines, "免费停车奖励");
            case TAX -> pay(p, tile.price(), null, lines, tile.name());
            case JAIL -> lines.add("只是探监，无事发生");
            case GO_TO_JAIL -> {
                sendToJail(p, lines);
            }
            case CHANCE, COMMUNITY -> {
                MPCard card = tile.type() == TileType.CHANCE ? deck.drawChance() : deck.drawCommunity();
                lines.add("抽到卡：「" + card.text() + "」");
                applyCard(p, card, diceTotal, lines, depth);
            }
            case PROPERTY, RAILROAD, UTILITY -> {
                Integer ownerSeat = owner.get(tile.index());
                if (ownerSeat == null) {
                    if (p.cash >= tile.price()) {
                        pendingBuyIndex = tile.index();
                        phase = Phase.BUY_DECISION;
                        lines.add(tile.name() + " 无主，可出价 " + tile.price() + " 购买");
                    } else {
                        lines.add(tile.name() + " 无主，但现金不足无法购买");
                    }
                } else if (ownerSeat == p.seatNo) {
                    lines.add("回到自己的地盘 " + tile.name());
                } else {
                    MPPlayer creditor = playerOf(ownerSeat);
                    int rent = rentOf(tile.index(), diceTotal);
                    lines.add("向 " + creditor.name + " 支付 " + tile.name() + " 租金 " + rent);
                    pay(p, rent, creditor, lines, "租金");
                }
            }
        }
    }

    /** 处理卡片效果。 */
    private void applyCard(MPPlayer p, MPCard card, int diceTotal, List<String> lines, int depth) {
        switch (card.kind()) {
            case CASH_GAIN -> grant(p, card.amount(), lines, "卡片奖励");
            case CASH_LOSS -> pay(p, card.amount(), null, lines, "卡片支出");
            case COLLECT_EACH -> {
                for (MPPlayer other : players) {
                    if (!other.isAlive() || other.seatNo == p.seatNo) continue;
                    pay(other, card.amount(), p, lines, "被 " + p.name + " 收取");
                }
            }
            case PAY_EACH -> {
                for (MPPlayer other : players) {
                    if (!other.isAlive() || other.seatNo == p.seatNo) continue;
                    pay(p, card.amount(), other, lines, "赔付 " + other.name);
                }
            }
            case GET_OUT_CARD -> {
                p.getOutCards++;
                lines.add("获得 1 张免狱卡（现有 " + p.getOutCards + " 张）");
            }
            case GO_TO_JAIL -> sendToJail(p, lines);
            case REPAIR -> {
                int houses = 0;
                int hotels = 0;
                for (Map.Entry<Integer, Integer> e : p.houses.entrySet()) {
                    int h = e.getValue();
                    if (h == 5) hotels++; else if (h > 0) houses += h;
                }
                int fee = houses * card.perHouse() + hotels * card.perHotel();
                if (fee > 0) {
                    lines.add("房屋修缮费 " + fee + "（" + houses + " 房 / " + hotels + " 酒店）");
                    pay(p, fee, null, lines, "修缮费");
                }
            }
            case MOVE_TO -> {
                int target = card.targetIndex();
                int to = target == -3 ? (p.position - 3 + 40) % 40 : target;
                if (target == 0) lines.add("前往起点");
                p.position = to;
                Tile dest = MPTiles.TILES.get(to);
                lines.add("移动到 " + dest.name());
                resolveTile(p, dest, diceTotal, lines, depth + 1);
            }
        }
    }

    /** 送进监狱，并清掉买地挂起。 */
    private void sendToJail(MPPlayer p, List<String> lines) {
        p.position = 10;
        p.jailTurns = 0;
        pendingBuyIndex = null;
        if (phase == Phase.BUY_DECISION) phase = Phase.BUILD;
        lines.add(p.name + " 被送进监狱");
    }

    /** 买地（BUY_DECISION 阶段）。 */
    public Outcome buy(int seatNo) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase != Phase.BUY_DECISION || pendingBuyIndex == null) return Outcome.rejected("WRONG_PHASE");
        MPPlayer p = playerOf(seatNo);
        if (p == null || !p.isAlive() || seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");
        Tile tile = MPTiles.TILES.get(pendingBuyIndex);
        if (owner.containsKey(tile.index())) return Outcome.rejected("ALREADY_OWNED");
        if (p.cash < tile.price()) return Outcome.rejected("NOT_ENOUGH_CASH");
        p.cash -= tile.price();
        owner.put(tile.index(), seatNo);
        List<String> lines = new ArrayList<>();
        lines.add(p.name + " 以 " + tile.price() + " 买下 " + tile.name());
        pendingBuyIndex = null;
        phase = Phase.BUILD;
        lastMessage = String.join("；", lines);
        return new Outcome(true, null, event("BUY", seatNo, lines, 0, false));
    }

    /** 放弃购买（BUY_DECISION 阶段）。基础版直接流拍，不进入拍卖。 */
    public Outcome pass(int seatNo) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase != Phase.BUY_DECISION || pendingBuyIndex == null) return Outcome.rejected("WRONG_PHASE");
        MPPlayer p = playerOf(seatNo);
        if (p == null || !p.isAlive() || seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");
        Tile tile = MPTiles.TILES.get(pendingBuyIndex);
        List<String> lines = new ArrayList<>();
        lines.add(p.name + " 放弃购买 " + tile.name());
        pendingBuyIndex = null;
        phase = Phase.BUILD;
        lastMessage = String.join("；", lines);
        return new Outcome(true, null, event("PASS", seatNo, lines, 0, false));
    }

    /** 建房/升级酒店（BUILD 阶段）：需集齐同色、现金足够、房屋数 0..4 递增。 */
    public Outcome build(int seatNo, int tileIndex) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase != Phase.BUILD) return Outcome.rejected("WRONG_PHASE");
        MPPlayer p = playerOf(seatNo);
        if (p == null || !p.isAlive() || seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");
        if (tileIndex < 0 || tileIndex >= 40) return Outcome.rejected("INVALID_TILE");
        Tile tile = MPTiles.TILES.get(tileIndex);
        if (!tile.isBuildable()) return Outcome.rejected("NOT_BUILDABLE");
        if (!Integer.valueOf(seatNo).equals(owner.get(tileIndex))) return Outcome.rejected("NOT_OWNER");
        if (!ownsWholeColor(seatNo, tile.colorGroup())) return Outcome.rejected("COLOR_NOT_COMPLETE");
        int current = p.housesOf(tileIndex);
        if (current >= 5) return Outcome.rejected("MAX_HOUSES");
        if (p.cash < tile.buildCost()) return Outcome.rejected("NOT_ENOUGH_CASH");
        p.cash -= tile.buildCost();
        p.houses.put(tileIndex, current + 1);
        List<String> lines = new ArrayList<>();
        String what = current == 4 ? "酒店" : "第 " + (current + 1) + " 栋房";
        lines.add(p.name + " 在 " + tile.name() + " 建造" + what + "，花费 " + tile.buildCost());
        lastMessage = String.join("；", lines);
        return new Outcome(true, null, event("BUILD", seatNo, lines, 0, false));
    }

    /** 蹲狱时掷骰前使用免狱卡出狱（ROLL 阶段）。 */
    public Outcome useGetOutCard(int seatNo) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase != Phase.ROLL) return Outcome.rejected("WRONG_PHASE");
        MPPlayer p = playerOf(seatNo);
        if (p == null || seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");
        if (!p.inJail()) return Outcome.rejected("NOT_IN_JAIL");
        if (p.getOutCards <= 0) return Outcome.rejected("NO_GET_OUT_CARD");
        p.getOutCards--;
        p.jailTurns = -1;
        List<String> lines = new ArrayList<>();
        lines.add(p.name + " 使用免狱卡出狱");
        lastMessage = String.join("；", lines);
        return new Outcome(true, null, event("USE_GET_OUT_CARD", seatNo, lines, 0, false));
    }

    /** 蹲狱时掷骰前直接付保释金出狱（ROLL 阶段）。 */
    public Outcome payJailFine(int seatNo) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase != Phase.ROLL) return Outcome.rejected("WRONG_PHASE");
        MPPlayer p = playerOf(seatNo);
        if (p == null || seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");
        if (!p.inJail()) return Outcome.rejected("NOT_IN_JAIL");
        List<String> lines = new ArrayList<>();
        if (!pay(p, MPTiles.JAIL_FINE, null, lines, "保释金")) {
            lastMessage = String.join("；", lines);
            return new Outcome(true, null, event("PAY_FINE", seatNo, lines, 0, checkGameOver(lines)));
        }
        p.jailTurns = -1;
        lines.add(p.name + " 支付保释金 " + MPTiles.JAIL_FINE + " 出狱");
        lastMessage = String.join("；", lines);
        return new Outcome(true, null, event("PAY_FINE", seatNo, lines, 0, false));
    }

    /** 结束回合（BUILD 阶段或蹲狱跳过）：推进到下一个存活玩家。 */
    public Outcome endTurn(int seatNo) {
        if (finished) return Outcome.rejected("NOT_PLAYING");
        if (phase == Phase.BUY_DECISION) return Outcome.rejected("RESOLVE_BUY_FIRST");
        MPPlayer p = playerOf(seatNo);
        if (p == null || !p.isAlive() || seatNo != currentSeatNo()) return Outcome.rejected("NOT_YOUR_TURN");

        int next = advance();
        if (next == players.get(0).getSeatNo()) round++;
        if (round > maxRounds) {
            finishByAssets();
            List<String> lines = new ArrayList<>();
            lines.add("达到回合上限 " + maxRounds + "，按总资产结算");
            lastMessage = String.join("；", lines);
            return new Outcome(true, null, event("END_TURN", seatNo, lines, 0, true));
        }

        pendingBuyIndex = null;
        phase = Phase.ROLL;
        List<String> lines = new ArrayList<>();
        lines.add("轮到 " + playerOf(currentSeatNo()).name + "（第 " + round + " 轮）");
        lastMessage = String.join("；", lines);
        return new Outcome(true, null, event("END_TURN", seatNo, lines, 0, false));
    }

    /** 返回下一个存活座位，并更新 currentIdx。 */
    private int advance() {
        if (aliveCount() <= 1) return currentSeatNo();
        for (int step = 1; step <= players.size(); step++) {
            int idx = (currentIdx + step) % players.size();
            if (players.get(idx).isAlive()) {
                currentIdx = idx;
                return players.get(idx).getSeatNo();
            }
        }
        return currentSeatNo();
    }

    // ---- 资金与破产 ----

    /** 收款（银行或他人付款给 p）。 */
    private void grant(MPPlayer p, int amount, List<String> lines, String reason) {
        if (amount <= 0) return;
        p.cash += amount;
        lines.add(p.name + " 因" + reason + "获得 " + amount);
    }

    /**
     * 付款：现金不足时自动变现（卖房得半价、卖地产得半价）直到够付；
     * 全部变现仍不足则破产，剩余现金转债主，地产按半价变现后释放。
     * 返回是否足额支付。
     */
    private boolean pay(MPPlayer p, int amount, MPPlayer creditor, List<String> lines, String reason) {
        if (amount <= 0) return true;
        if (p.cash >= amount) {
            p.cash -= amount;
            if (creditor != null) creditor.cash += amount;
            return true;
        }

        // 自动变现：先卖房（半价），再卖地产（半价）
        for (Map.Entry<Integer, Integer> e : new ArrayList<>(p.houses.entrySet())) {
            if (p.cash >= amount) break;
            int h = e.getValue();
            if (h <= 0) continue;
            int refund = h * MPTiles.TILES.get(e.getKey()).buildCost() / 2;
            p.cash += refund;
            lines.add(p.name + " 变卖 " + MPTiles.TILES.get(e.getKey()).name() + " 建筑得 " + refund);
            p.houses.put(e.getKey(), 0);
        }
        for (Map.Entry<Integer, Integer> e : new ArrayList<>(owner.entrySet())) {
            if (p.cash >= amount) break;
            if (e.getValue() != p.seatNo) continue;
            Tile tile = MPTiles.TILES.get(e.getKey());
            int refund = tile.price() / 2;
            p.cash += refund;
            lines.add(p.name + " 半价出售 " + tile.name() + " 得 " + refund);
            owner.remove(e.getKey());
            p.houses.remove(e.getKey());
        }

        if (p.cash >= amount) {
            p.cash -= amount;
            if (creditor != null) creditor.cash += amount;
            return true;
        }

        // 资不抵债：破产出局，剩余现金转债主（或银行）
        int rest = Math.max(0, p.cash);
        p.cash = 0;
        if (creditor != null) creditor.cash += rest;
        eliminate(p, lines, "破产（" + reason + "）");
        return false;
    }

    private void eliminate(MPPlayer p, List<String> lines, String reason) {
        p.alive = false;
        eliminationOrder.add(p.seatNo);
        // 释放其名下所有地产与建筑
        for (Map.Entry<Integer, Integer> e : new ArrayList<>(owner.entrySet())) {
            if (e.getValue() == p.seatNo) {
                owner.remove(e.getKey());
                p.houses.remove(e.getKey());
            }
        }
        p.houses.clear();
        lines.add(p.name + " " + reason + "，出局");
        // 若当前出局者是行动者，推进到下一位
        if (p.getSeatNo() == currentSeatNo() && !finished) {
            advance();
            pendingBuyIndex = null;
        }
    }

    /** 破产减员后判定是否只剩一人。 */
    private boolean checkGameOver(List<String> lines) {
        if (finished || aliveCount() > 1) return false;
        for (MPPlayer p : players) {
            if (p.isAlive()) {
                winnerSeatNo = p.getSeatNo();
                break;
            }
        }
        finish(lines);
        return true;
    }

    /** 回合上限：按总资产排名裁决。 */
    private void finishByAssets() {
        List<MPPlayer> sorted = new ArrayList<>();
        for (MPPlayer p : players) if (p.isAlive()) sorted.add(p);
        sorted.sort(Comparator.comparingInt(this::netWorth).reversed()
            .thenComparingInt(MPPlayer::getSeatNo));
        winnerSeatNo = sorted.isEmpty() ? -1 : sorted.get(0).seatNo;
        buildRankings(sorted);
        finished = true;
        phase = Phase.FINISHED;
    }

    private void finish(List<String> lines) {
        List<MPPlayer> sorted = new ArrayList<>();
        for (MPPlayer p : players) if (p.isAlive()) sorted.add(p);
        buildRankings(sorted);
        finished = true;
        phase = Phase.FINISHED;
        if (!lines.isEmpty()) lines.add("对局结束，胜者 " + (playerOf(winnerSeatNo) == null ? "?" : playerOf(winnerSeatNo).name));
    }

    /** 冠军第一；其余按出局顺序倒序（越晚出局越靠前）。 */
    private void buildRankings(List<MPPlayer> aliveSorted) {
        List<Integer> ordered = new ArrayList<>();
        for (MPPlayer p : aliveSorted) ordered.add(p.seatNo);
        List<Integer> rest = new ArrayList<>();
        for (MPPlayer p : players) if (p.getSeatNo() != winnerSeatNo) rest.add(p.getSeatNo());
        rest.sort(Comparator.comparingInt((Integer s) -> {
            int at = eliminationOrder.indexOf(s);
            return at < 0 ? Integer.MAX_VALUE : at;
        }).reversed().thenComparingInt(Integer::intValue));
        for (Integer s : rest) if (!ordered.contains(s)) ordered.add(s);

        List<Rank> result = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            int seat = ordered.get(i);
            MPPlayer p = playerOf(seat);
            result.add(new Rank(seat, p == null ? "" : p.name, netWorth(p), i + 1));
        }
        rankings = List.copyOf(result);
    }

    // ---- 测试钩子（包可见，仅供同包单测精确构造场景，不进公共 API）----

    /** 直接把地产赋给某座位（绕过骰子），用于构造集齐色组场景。 */
    void assignForTest(int seatNo, int tileIndex) { owner.put(tileIndex, seatNo); }

    /** 直接设置现金，用于构造付不起租金/破产场景。 */
    void setCashForTest(int seatNo, int cash) {
        MPPlayer p = playerOf(seatNo);
        if (p != null) p.cash = cash;
    }

    /** 直接设置玩家所在格（构造落租场景）。 */
    void setPositionForTest(int seatNo, int position) {
        MPPlayer p = playerOf(seatNo);
        if (p != null) p.position = position;
    }

    // ---- 结果类型 ----

    public record Outcome(boolean ok, String reason, Event event) {
        public static Outcome rejected(String reason) { return new Outcome(false, reason, null); }
    }

    /** 公开事件：只含播报文案与公开状态变化，无隐藏信息。 */
    public record Event(String action, int seatNo, List<String> lines, int diceTotal, boolean gameOver) {
    }

    private Event event(String action, int seatNo, List<String> lines, int diceTotal, boolean gameOver) {
        return new Event(action, seatNo, List.copyOf(lines), diceTotal, gameOver);
    }

    /** 排名：score=总资产，rank 从 1 起。 */
    public record Rank(int seatNo, String name, int score, int rank) {
    }
}
