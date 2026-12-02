package org.dromara.ludo.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import java.util.function.IntSupplier;

/**
 * 飞行棋对局状态机（纯逻辑，无 IO、无 Spring、无锁）。
 * 串行化由 {@code LudoRoom} 的 synchronized 方法保证，单测可用固定 seed / IntSupplier 注入骰面。
 *
 * <p>规则（简化版）：
 * <ul>
 *   <li>2-4 人，座位 1-4 对应 red/yellow/blue/green，每人 4 枚棋子；跑道 52 格环形，
 *       座位 i 的起点格 = (i-1)*13，四种颜色起点格为安全格。</li>
 *   <li>棋子 progress：-1=机场；0-51=跑道（绝对格 = 起点格 + progress mod 52）；
 *       52-56=终点航道 0-5；57=终点完成。</li>
 *   <li>掷 6 可起飞（也可移动跑道上棋子）并再掷一次；连续 3 次 6 本回合作废换人。</li>
 *   <li>掷非 6 必须选一枚在场棋子前进；无棋可动则跳过换人。</li>
 *   <li>落在非安全格的对手棋子被撞回机场；己方可共存；进入终点航道需精确点数到 5，
 *       超过则不可移动。</li>
 *   <li>首位 4 枚棋子全部到达终点者获胜并终局，其余按完成数/进度排名。</li>
 * </ul>
 */
public class LudoBoard {

    public static final int TRACK_SIZE = 52;
    public static final int PIECES_PER_PLAYER = 4;
    /** 终点航道最后一格（0-5），精确到达才算完成 */
    public static final int HOME_LANE_LAST = 5;
    /** 从起点格算起走满 57 步到达终点（52 步进航道 + 5 步到终点） */
    public static final int FINISH_PROGRESS = TRACK_SIZE + HOME_LANE_LAST;
    public static final int MAX_CONSECUTIVE_SIX = 3;
    /** 安全格：四种颜色的起点格 */
    public static final int[] SAFE_CELLS = {0, 13, 26, 39};
    public static final String[] COLORS = {"red", "yellow", "blue", "green"};

    public enum PieceState { AT_BASE, ON_TRACK, FINISHED }

    public enum Phase { AWAIT_ROLL, AWAIT_MOVE, FINISHED }

    /** 棋子：progress 是唯一真相，trackPos/homePos 是派生展示值 */
    public static final class Piece {
        private final int id;
        private final int ownerSeatNo;
        private PieceState state = PieceState.AT_BASE;
        private int progress = -1;
        private int trackPos = -1;
        private int homePos = -1;

        private Piece(int id, int ownerSeatNo) {
            this.id = id;
            this.ownerSeatNo = ownerSeatNo;
        }

        public int id() { return id; }

        public int ownerSeatNo() { return ownerSeatNo; }

        public PieceState state() { return state; }

        public int progress() { return progress; }

        /** 跑道绝对格 0-51；不在跑道上时为 -1 */
        public int trackPos() { return trackPos; }

        /** 终点航道格 0-5；不在航道/机场时为 -1（完成时保留 5） */
        public int homePos() { return homePos; }
    }

    /** 一次动作的移动前后摘要 */
    public record PieceMove(int seatNo, int pieceId,
                            PieceState fromState, int fromTrackPos, int fromHomePos,
                            PieceState toState, int toTrackPos, int toHomePos) {
    }

    /** 被撞回机场的棋子 */
    public record Capture(int seatNo, int pieceId, int trackPos) {
    }

    /**
     * 动作结果。ok=false 时 reason 为拒绝码、event 为可读原因；
     * ok=true 时 event 为事件描述，extraRoll 表示掷 6 后原玩家继续，skipped 表示跳过回合。
     */
    public record Outcome(boolean ok, String reason, String event, int seatNo, Integer dice,
                          Integer pieceId, PieceMove move, List<Capture> captures,
                          boolean extraRoll, boolean skipped, boolean gameOver, Integer nextSeatNo) {
        public static Outcome rejected(int seatNo, String reason, String event) {
            return new Outcome(false, reason, event, seatNo, null, null, null, List.of(),
                false, false, false, null);
        }
    }

    /** 名次：先完成者优先，其余按完成枚数、总进度、座位号排序 */
    public record Rank(int seatNo, int finishedCount, int progress, int rank) {
    }

    private final List<Integer> seats;
    private final Map<Integer, List<Piece>> piecesBySeat = new LinkedHashMap<>();
    private final IntSupplier diceSupplier;
    private final List<Integer> finishOrder = new ArrayList<>();

    private Phase phase = Phase.AWAIT_ROLL;
    private int turnIdx;
    private Integer dice;
    private int consecutiveSixes;
    private boolean finished;
    private String lastEvent = "对局开始，座位 1 先掷骰";

    // ---- 构造 ----

    public LudoBoard(long seed) {
        this(defaultSeats(), seed);
    }

    public LudoBoard(List<Integer> seats, long seed) {
        this(seats, new Random(seed));
    }

    public LudoBoard(Random random) {
        this(defaultSeats(), random);
    }

    public LudoBoard(List<Integer> seats, Random random) {
        this(seats, () -> random.nextInt(6) + 1);
    }

    /** 固定骰面序列的构造器，便于单测构造精确局面（每次调用返回 1-6） */
    public LudoBoard(List<Integer> seats, IntSupplier diceSupplier) {
        if (seats == null || seats.size() < 2 || seats.size() > 4) {
            throw new IllegalArgumentException("飞行棋需要 2-4 名玩家");
        }
        TreeSet<Integer> ordered = new TreeSet<>(seats);
        for (int seat : ordered) {
            if (seat < 1 || seat > 4) throw new IllegalArgumentException("座位号必须 1-4: " + seat);
        }
        this.seats = List.copyOf(ordered);
        this.diceSupplier = diceSupplier;
        for (int seat : this.seats) {
            List<Piece> list = new ArrayList<>(PIECES_PER_PLAYER);
            for (int i = 0; i < PIECES_PER_PLAYER; i++) list.add(new Piece(i, seat));
            piecesBySeat.put(seat, list);
        }
    }

    public static LudoBoard create(Collection<Integer> seats, long seed) {
        return new LudoBoard(new ArrayList<>(seats), seed);
    }

    private static List<Integer> defaultSeats() {
        return List.of(1, 2);
    }

    // ---- 查询 ----

    public boolean isFinished() { return finished; }

    public Phase phase() { return phase; }

    public Integer dice() { return dice; }

    public int consecutiveSixes() { return consecutiveSixes; }

    public int currentSeatNo() { return seats.get(turnIdx); }

    public List<Integer> seatNos() { return seats; }

    public String lastEvent() { return lastEvent; }

    public List<Piece> pieces() {
        List<Piece> all = new ArrayList<>(seats.size() * PIECES_PER_PLAYER);
        for (int seat : seats) all.addAll(piecesBySeat.get(seat));
        return List.copyOf(all);
    }

    public List<Piece> piecesOf(int seatNo) {
        List<Piece> list = piecesBySeat.get(seatNo);
        return list == null ? List.of() : List.copyOf(list);
    }

    public Piece piece(int seatNo, int pieceId) {
        List<Piece> list = piecesBySeat.get(seatNo);
        if (list == null || pieceId < 0 || pieceId >= list.size()) return null;
        return list.get(pieceId);
    }

    public static int startCell(int seatNo) { return (seatNo - 1) * 13; }

    public static String colorOf(int seatNo) {
        return seatNo >= 1 && seatNo <= 4 ? COLORS[seatNo - 1] : "unknown";
    }

    public static boolean isSafeCell(int cell) {
        for (int safe : SAFE_CELLS) {
            if (safe == cell) return true;
        }
        return false;
    }

    public Integer winnerSeatNo() {
        return finishOrder.isEmpty() ? null : finishOrder.get(0);
    }

    public List<Rank> rankings() {
        List<Rank> result = new ArrayList<>();
        int rank = 1;
        for (int seat : finishOrder) {
            result.add(new Rank(seat, PIECES_PER_PLAYER, FINISH_PROGRESS * PIECES_PER_PLAYER, rank++));
        }
        Comparator<Integer> restOrder = Comparator
            .<Integer>comparingInt(this::finishedCount).reversed()
            .thenComparing(Comparator.<Integer>comparingInt(this::totalProgress).reversed())
            .thenComparingInt(Integer::intValue);
        for (int seat : seats.stream().filter(s -> !finishOrder.contains(s)).sorted(restOrder).toList()) {
            result.add(new Rank(seat, finishedCount(seat), totalProgress(seat), rank++));
        }
        return List.copyOf(result);
    }

    // ---- 动作：掷骰 ----

    public Outcome roll() {
        int seat = currentSeatNo();
        if (finished) return Outcome.rejected(seat, "GAME_OVER", "对局已结束");
        if (phase != Phase.AWAIT_ROLL) return Outcome.rejected(seat, "PHASE", "当前不能掷骰");

        int value = diceSupplier.getAsInt();
        dice = value;
        String event = "座位 " + seat + " 掷出 " + value;
        if (value == 6) {
            consecutiveSixes++;
        } else {
            consecutiveSixes = 0;
        }

        if (consecutiveSixes >= MAX_CONSECUTIVE_SIX) {
            Integer next = advanceTurn();
            event += "，连续三次 6，本回合作废换人";
            lastEvent = event;
            return new Outcome(true, null, event, seat, value, null, null, List.of(),
                false, true, false, next);
        }

        if (movablePieces(seat, value).isEmpty()) {
            Integer next = advanceTurn();
            event += "，无棋可动，跳过回合";
            lastEvent = event;
            return new Outcome(true, null, event, seat, value, null, null, List.of(),
                false, true, false, next);
        }

        phase = Phase.AWAIT_MOVE;
        lastEvent = event;
        return new Outcome(true, null, event, seat, value, null, null, List.of(),
            false, false, false, seat);
    }

    // ---- 动作：选棋 ----

    public Outcome selectPiece(int seatNo, int pieceId) {
        if (finished) return Outcome.rejected(seatNo, "GAME_OVER", "对局已结束");
        if (phase != Phase.AWAIT_MOVE) return Outcome.rejected(seatNo, "PHASE", "当前不是选棋阶段");
        if (seatNo != currentSeatNo()) return Outcome.rejected(seatNo, "NOT_YOUR_TURN", "还没轮到你");
        Integer value = dice;
        if (value == null) return Outcome.rejected(seatNo, "NO_DICE", "尚未掷骰");

        Piece p = piece(seatNo, pieceId);
        if (p == null) return Outcome.rejected(seatNo, "INVALID_PIECE", "棋子不存在");
        String illegal = switch (p.state) {
            case AT_BASE -> value == 6 ? null : "BASE_NEEDS_SIX";
            case FINISHED -> "ALREADY_FINISHED";
            case ON_TRACK -> p.progress + value > FINISH_PROGRESS ? "EXCEED_FINISH" : null;
        };
        if (illegal != null) {
            return Outcome.rejected(seatNo, illegal, rejectEvent(illegal, seatNo, pieceId));
        }

        PieceState fromState = p.state;
        int fromTrack = p.trackPos;
        int fromHome = p.homePos;
        List<Capture> captures = List.of();
        String event = "座位 " + seatNo + " 的 " + pieceId + " 号棋子";

        if (fromState == PieceState.AT_BASE) {
            p.state = PieceState.ON_TRACK;
            p.progress = 0;
            p.trackPos = startCell(seatNo);
            p.homePos = -1;
            lastEvent = event + "起飞至跑道 " + p.trackPos;
        } else {
            int next = p.progress + value;
            p.progress = next;
            if (next == FINISH_PROGRESS) {
                p.state = PieceState.FINISHED;
                p.trackPos = -1;
                p.homePos = HOME_LANE_LAST;
                lastEvent = event + "到达终点";
            } else if (next >= TRACK_SIZE) {
                p.state = PieceState.ON_TRACK;
                p.trackPos = -1;
                p.homePos = next - TRACK_SIZE;
                lastEvent = event + "进入终点航道 " + p.homePos;
            } else {
                p.trackPos = (startCell(seatNo) + next) % TRACK_SIZE;
                p.homePos = -1;
                lastEvent = event + "移动到跑道 " + p.trackPos;
                if (!isSafeCell(p.trackPos)) {
                    captures = captureAt(p.trackPos, seatNo);
                    if (!captures.isEmpty()) {
                        StringBuilder sb = new StringBuilder(lastEvent);
                        for (Capture c : captures) {
                            sb.append("，撞回座位 ").append(c.seatNo()).append(" 的 ")
                                .append(c.pieceId()).append(" 号棋子");
                        }
                        lastEvent = sb.toString();
                    }
                }
            }
        }

        PieceMove move = new PieceMove(seatNo, pieceId, fromState, fromTrack, fromHome,
            p.state, p.trackPos, p.homePos);
        refreshFinished();

        if (finished) {
            phase = Phase.FINISHED;
            return new Outcome(true, null, lastEvent, seatNo, value, pieceId, move, captures,
                false, false, true, null);
        }
        if (value == 6) {
            phase = Phase.AWAIT_ROLL;
            dice = null;
            return new Outcome(true, null, lastEvent, seatNo, value, pieceId, move, captures,
                true, false, false, seatNo);
        }
        Integer next = advanceTurn();
        return new Outcome(true, null, lastEvent, seatNo, value, pieceId, move, captures,
            false, false, false, next);
    }

    // ---- 内部 ----

    private static String rejectEvent(String reason, int seat, int pieceId) {
        return switch (reason) {
            case "BASE_NEEDS_SIX" -> "掷出 6 才能从机场起飞";
            case "EXCEED_FINISH" -> "点数过大，超过终点，棋子留在原地";
            case "ALREADY_FINISHED" -> "该棋子已到达终点";
            default -> "座位 " + seat + " 的 " + pieceId + " 号棋子本回合不能移动";
        };
    }

    private List<Piece> movablePieces(int seat, int value) {
        List<Piece> movable = new ArrayList<>();
        for (Piece p : piecesOf(seat)) {
            if (switch (p.state) {
                case AT_BASE -> value == 6;
                case ON_TRACK -> p.progress + value <= FINISH_PROGRESS;
                case FINISHED -> false;
            }) {
                movable.add(p);
            }
        }
        return movable;
    }

    private List<Capture> captureAt(int cell, int attackerSeat) {
        List<Capture> captured = new ArrayList<>();
        for (int seat : seats) {
            if (seat == attackerSeat) continue;
            for (Piece q : piecesBySeat.get(seat)) {
                if (q.state == PieceState.ON_TRACK && q.progress < TRACK_SIZE && q.trackPos == cell) {
                    q.state = PieceState.AT_BASE;
                    q.progress = -1;
                    q.trackPos = -1;
                    q.homePos = -1;
                    captured.add(new Capture(seat, q.id, cell));
                }
            }
        }
        return captured;
    }

    private void refreshFinished() {
        for (int seat : seats) {
            if (finishedCount(seat) == PIECES_PER_PLAYER && !finishOrder.contains(seat)) {
                finishOrder.add(seat);
            }
        }
        if (!finishOrder.isEmpty()) finished = true;
    }

    private int finishedCount(int seat) {
        int n = 0;
        for (Piece p : piecesOf(seat)) {
            if (p.state == PieceState.FINISHED) n++;
        }
        return n;
    }

    private int totalProgress(int seat) {
        int total = 0;
        for (Piece p : piecesOf(seat)) {
            if (p.progress > 0) total += p.progress;
        }
        return total;
    }

    private Integer advanceTurn() {
        consecutiveSixes = 0;
        dice = null;
        phase = Phase.AWAIT_ROLL;
        if (seats.isEmpty()) return null;
        turnIdx = (turnIdx + 1) % seats.size();
        return seats.get(turnIdx);
    }
}
