package org.dromara.ludo.manager;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.enums.RoomStatus;
import org.dromara.game.common.room.GameRoom;
import org.dromara.ludo.domain.vo.LudoRoomVO;
import org.dromara.ludo.domain.vo.LudoSnapshotVO;
import org.dromara.ludo.engine.LudoBoard;
import org.dromara.ludo.service.LudoActionLogBO;
import org.dromara.ludo.service.LudoMatchRecorder;
import org.dromara.ludo.service.LudoPlayerRef;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 飞行棋房间：2-4 人、房主开局、掷骰/选棋串行结算（房间级锁）。
 *
 * <p>并发要点：{@link #roll(String)} 与 {@link #selectPiece(String, int)} 都是 synchronized，
 * 骰面与移动只在锁内推进；落库异常由本类兜底捕获，不影响对局。
 */
@Slf4j
public class LudoRoom extends GameRoom {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 4;

    public enum SeatResult { SUCCESS, NOT_WAITING, SEAT_TAKEN, ROOM_FULL, INVALID_SEAT }

    public enum StartResult { SUCCESS, NOT_HOST, NOT_WAITING, NOT_ENOUGH_PLAYERS }

    @Getter
    private final int maxPlayers;

    private final LudoMatchRecorder recorder;

    private final TreeMap<Integer, String> seats = new TreeMap<>();

    private final Map<Integer, Boolean> seatOnline = new HashMap<>();

    /** 玩家名 → sys_user.user_id（REST 建/坐时按 token 绑定，未绑定视为游客） */
    private final Map<String, Long> userIdByName = new HashMap<>();

    /** 本房间当前对局的 DB 主键（开局落库后回填） */
    @Getter
    private volatile Long matchId;

    /** 状态版本号（action_log.state_version，每次成功动作 +1） */
    private final AtomicInteger stateVersion = new AtomicInteger();

    /** 本局成功动作数（action_log.round_no 与 game_match.total_rounds 的口径） */
    @Getter
    private volatile int actionCount;

    @Getter
    private volatile LudoBoard board;

    @Getter
    private volatile List<LudoBoard.Rank> rankings = List.of();

    public LudoRoom(String roomId, String hostName, int maxPlayers) {
        this(roomId, hostName, maxPlayers, LudoMatchRecorder.NOOP);
    }

    public LudoRoom(String roomId, String hostName, int maxPlayers, LudoMatchRecorder recorder) {
        super(roomId, hostName);
        if (maxPlayers < MIN_PLAYERS || maxPlayers > MAX_PLAYERS) {
            throw new IllegalArgumentException("飞行棋房间容量必须 2-4: " + maxPlayers);
        }
        this.maxPlayers = maxPlayers;
        this.recorder = recorder == null ? LudoMatchRecorder.NOOP : recorder;
    }

    // ---- 座位与开局 ----

    public synchronized SeatResult takeSeat(String playerName, Integer seatNo) {
        if (getStatus() != RoomStatus.WAITING) return SeatResult.NOT_WAITING;

        boolean wasSeated = seats.containsValue(playerName);
        if (!wasSeated && seats.size() >= maxPlayers) return SeatResult.ROOM_FULL;

        Integer target = seatNo;
        if (target != null && (target < 1 || target > maxPlayers)) return SeatResult.INVALID_SEAT;
        if (target == null) target = firstFreeSeat();
        String occupied = seats.get(target);
        if (occupied != null && !occupied.equals(playerName)) return SeatResult.SEAT_TAKEN;

        Integer oldSeat = seatOf(playerName);
        if (oldSeat != null) {
            seats.remove(oldSeat);
            seatOnline.remove(oldSeat);
        }
        seats.put(target, playerName);
        seatOnline.put(target, isConnected(playerName));
        touch();
        log.info("房间 {} 入座: {} -> 座位 {}（{}/{}）", getRoomId(), playerName, target, seats.size(), maxPlayers);
        return SeatResult.SUCCESS;
    }

    public synchronized boolean standUp(String playerName) {
        if (getStatus() != RoomStatus.WAITING) return false;
        Integer seat = seatOf(playerName);
        if (seat == null) return false;
        seats.remove(seat);
        seatOnline.remove(seat);
        touch();
        return true;
    }

    public synchronized StartResult startGame(String playerName) {
        if (getHostName() == null || !getHostName().equals(playerName)) return StartResult.NOT_HOST;
        if (getStatus() != RoomStatus.WAITING) return StartResult.NOT_WAITING;
        if (seats.size() < MIN_PLAYERS) return StartResult.NOT_ENOUGH_PLAYERS;

        long seed = new Random().nextLong();
        this.board = LudoBoard.create(new ArrayList<>(seats.keySet()), seed);
        this.status = RoomStatus.PLAYING;
        this.actionCount = 0;
        this.rankings = List.of();
        try {
            recorder.onStart(this, seed, seats.size(), playerRefs());
        } catch (Exception e) {
            log.error("房间 {} 开局落库失败（对局不受影响）: {}", getRoomId(), e.getMessage(), e);
        }
        touch();
        log.info("房间 {} 开局: {} 人, seed={}", getRoomId(), seats.size(), seed);
        return StartResult.SUCCESS;
    }

    // ---- 对局动作（串行） ----

    /** 掷骰：仅当前玩家、AWAIT_ROLL 阶段有效；结果由引擎结算，房间负责落库与终局 */
    public synchronized LudoBoard.Outcome roll(String playerName) {
        Integer seat = seatOf(playerName);
        if (seat == null) return LudoBoard.Outcome.rejected(0, "NOT_IN_GAME", "你还没有入座");
        if (board == null || getStatus() != RoomStatus.PLAYING) {
            return LudoBoard.Outcome.rejected(seat, "NOT_PLAYING", "对局未开始或已结束");
        }
        LudoBoard.Outcome outcome = board.roll();
        if (outcome.ok()) {
            onActionSucceeded("ROLL", outcome);
        }
        return outcome;
    }

    /** 选棋：pieceId 为玩家自己的棋子编号 0-3，必须来自 payload */
    public synchronized LudoBoard.Outcome selectPiece(String playerName, int pieceId) {
        Integer seat = seatOf(playerName);
        if (seat == null) return LudoBoard.Outcome.rejected(0, "NOT_IN_GAME", "你还没有入座");
        if (board == null || getStatus() != RoomStatus.PLAYING) {
            return LudoBoard.Outcome.rejected(seat, "NOT_PLAYING", "对局未开始或已结束");
        }
        LudoBoard.Outcome outcome = board.selectPiece(seat, pieceId);
        if (outcome.ok()) {
            onActionSucceeded("SELECT_PIECE", outcome);
        }
        return outcome;
    }

    private void onActionSucceeded(String actionType, LudoBoard.Outcome outcome) {
        actionCount++;
        logAction(actionType, outcome);
        finishIfNeeded();
        touch();
    }

    /** 终局：状态置 FINISHED，并只落一次名次 */
    private void finishIfNeeded() {
        if (board == null || !board.isFinished()) return;
        if (getStatus() == RoomStatus.FINISHED) return;
        this.status = RoomStatus.FINISHED;
        this.rankings = board.rankings();
        try {
            recorder.onFinish(this, rankings);
        } catch (Exception e) {
            log.error("房间 {} 终局落库失败（对局不受影响）: {}", getRoomId(), e.getMessage(), e);
        }
        log.info("房间 {} 终局, 胜者座位 {}", getRoomId(), board.winnerSeatNo());
    }

    // ---- 对局落库 ----

    private void logAction(String actionType, LudoBoard.Outcome outcome) {
        int version = stateVersion.incrementAndGet();
        Long currentMatch = matchId;
        if (currentMatch == null) return;
        try {
            recorder.onAction(this, new LudoActionLogBO(currentMatch, actionCount, outcome.seatNo(),
                userIdOfSeat(outcome.seatNo()), actionType, "srv-" + version,
                actionParams(actionType, outcome), version));
        } catch (Exception e) {
            log.error("房间 {} 行动日志落库失败（对局不受影响）: {}", getRoomId(), e.getMessage(), e);
        }
    }

    /** 复盘参数：字段全部来自引擎内部编码，event 做最小转义 */
    private String actionParams(String actionType, LudoBoard.Outcome outcome) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"action\":\"").append(actionType).append('"');
        sb.append(",\"dice\":").append(outcome.dice() == null ? "null" : outcome.dice());
        sb.append(",\"pieceId\":").append(outcome.pieceId() == null ? "null" : outcome.pieceId());
        if (outcome.move() != null) {
            LudoBoard.PieceMove m = outcome.move();
            sb.append(",\"from\":\"").append(m.fromState()).append(':').append(m.fromTrackPos())
                .append(':').append(m.fromHomePos()).append('"');
            sb.append(",\"to\":\"").append(m.toState()).append(':').append(m.toTrackPos())
                .append(':').append(m.toHomePos()).append('"');
        }
        sb.append(",\"captures\":[");
        for (int i = 0; i < outcome.captures().size(); i++) {
            LudoBoard.Capture c = outcome.captures().get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"seatNo\":").append(c.seatNo()).append(",\"pieceId\":").append(c.pieceId())
                .append(",\"trackPos\":").append(c.trackPos()).append('}');
        }
        sb.append("],\"extraRoll\":").append(outcome.extraRoll())
            .append(",\"skipped\":").append(outcome.skipped())
            .append(",\"gameOver\":").append(outcome.gameOver())
            .append(",\"event\":\"").append(escape(outcome.event())).append("\"}");
        return sb.toString();
    }

    private static String escape(String text) {
        if (text == null) return "";
        return text.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    // ---- 玩家绑定 ----

    /** 玩家名 ↔ sys_user.user_id 绑定；同一真实用户一局只能占一个座位 */
    public synchronized void bindUser(String playerName, Long userId) {
        if (playerName == null || userId == null || userId <= 0) return;
        if (userIdByName.containsKey(playerName)) {
            userIdByName.put(playerName, userId);
            return;
        }
        for (Map.Entry<String, Long> e : userIdByName.entrySet()) {
            if (!e.getKey().equals(playerName) && userId.equals(e.getValue())) return;
        }
        userIdByName.put(playerName, userId);
    }

    /**
     * 玩家对应的落库 user_id：已绑定返回真实 ID；未绑定返回负座位哨兵
     * （保证 uk(match_id, user_id) 唯一键不冲突）；未入座返回 0。
     */
    public long boundUserIdOf(String playerName) {
        Long bound = userIdByName.get(playerName);
        if (bound != null) return bound;
        Integer seat = seatOf(playerName);
        return seat == null ? 0L : -(long) seat;
    }

    /** 开局落库回填 matchId（recorder.onStart 内部调用） */
    public void adoptMatchId(Long matchId) {
        this.matchId = matchId;
    }

    /** 开局时刻的座位绑定快照（座位号升序） */
    public synchronized List<LudoPlayerRef> playerRefs() {
        List<LudoPlayerRef> refs = new ArrayList<>(seats.size());
        for (Map.Entry<Integer, String> e : seats.entrySet()) {
            refs.add(new LudoPlayerRef(e.getKey(), e.getValue(), boundUserIdOf(e.getValue())));
        }
        return refs;
    }

    private long userIdOfSeat(int seatNo) {
        String name = seats.get(seatNo);
        return name == null ? -(long) seatNo : boundUserIdOf(name);
    }

    public String nameOfSeat(int seatNo) {
        return seats.get(seatNo);
    }

    // ---- 查询与视图 ----

    @Override
    protected void onConnectedChanged(String playerName, boolean connected) {
        Integer seat = seatOf(playerName);
        if (seat != null) seatOnline.put(seat, connected);
    }

    @Override
    protected Collection<String> participantNames() {
        return new ArrayList<>(seats.values());
    }

    public Integer seatOf(String playerName) {
        for (Map.Entry<Integer, String> e : seats.entrySet()) {
            if (e.getValue().equals(playerName)) return e.getKey();
        }
        return null;
    }

    public int seatedCount() {
        return seats.size();
    }

    public List<String> seatOrder() {
        return new ArrayList<>(seats.values());
    }

    public LudoRoomVO toVO(String viewerName) {
        List<LudoRoomVO.SeatVO> seatVOs = new ArrayList<>(maxPlayers);
        for (int no = 1; no <= maxPlayers; no++) {
            String name = seats.get(no);
            seatVOs.add(new LudoRoomVO.SeatVO(no, name,
                name != null && isConnected(name),
                name != null && isAfk(name)));
        }
        return new LudoRoomVO(getRoomId(), getHostName(), maxPlayers, getStatus(), seatVOs,
            seatOf(viewerName), afkPlayers());
    }

    /** 全量快照：飞行棋无隐藏信息，所有收件人共用，可全量广播 */
    public synchronized LudoSnapshotVO snapshot(String viewerName) {
        List<LudoSnapshotVO.PieceVO> pieces = new ArrayList<>();
        if (board != null) {
            for (LudoBoard.Piece p : board.pieces()) {
                pieces.add(new LudoSnapshotVO.PieceVO(p.ownerSeatNo(), nameOfSeat(p.ownerSeatNo()),
                    LudoBoard.colorOf(p.ownerSeatNo()), p.id(), p.state().name(),
                    p.trackPos() >= 0 ? p.trackPos() : null,
                    p.homePos() >= 0 ? p.homePos() : null, p.progress()));
            }
        }
        List<LudoSnapshotVO.RankVO> rankVOs = new ArrayList<>(rankings.size());
        for (LudoBoard.Rank r : rankings) {
            rankVOs.add(new LudoSnapshotVO.RankVO(r.seatNo(), nameOfSeat(r.seatNo()), r.rank(), r.finishedCount()));
        }
        return new LudoSnapshotVO(
            board == null ? null : board.phase().name(),
            getStatus().name(),
            board == null ? null : board.currentSeatNo(),
            board == null ? null : board.dice(),
            pieces,
            board == null ? null : board.lastEvent(),
            rankVOs);
    }

    private Integer firstFreeSeat() {
        for (int no = 1; no <= maxPlayers; no++) {
            if (!seats.containsKey(no)) return no;
        }
        return null;
    }
}
