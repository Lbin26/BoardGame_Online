package org.dromara.mp.manager;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.enums.RoomStatus;
import org.dromara.game.common.room.GameRoom;
import org.dromara.mp.domain.vo.MPRoomVO;
import org.dromara.mp.domain.vo.MPSnapshotVO;
import org.dromara.mp.engine.MPBoard;
import org.dromara.mp.engine.MPBoard.Event;
import org.dromara.mp.engine.MPBoard.Outcome;
import org.dromara.mp.engine.MPBoard.Rank;
import org.dromara.mp.service.MPActionLogBO;
import org.dromara.mp.service.MPMatchRecorder;
import org.dromara.mp.service.MPPlayerRef;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 大富翁房间：座位（2-8）、房主开局、动作串行结算（房间级锁）、落库失败 try/catch 兜底。
 *
 * <p>大富翁无隐藏信息，snapshot 中立（不按 viewer 定制），群发即可。
 */
@Slf4j
public class MPRoom extends GameRoom {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 8;

    public enum SeatResult { SUCCESS, NOT_WAITING, SEAT_TAKEN, ROOM_FULL, INVALID_SEAT }
    public enum StartResult { SUCCESS, NOT_HOST, NOT_WAITING, NOT_ENOUGH_PLAYERS }

    @Getter
    private final int maxPlayers;
    private final MPMatchRecorder recorder;

    private final TreeMap<Integer, String> seats = new TreeMap<>();
    private final Map<Integer, Boolean> seatOnline = new HashMap<>();
    private final Map<String, Long> userIdByName = new HashMap<>();

    @Getter
    private volatile Long matchId;
    @Getter
    private volatile long seed;
    private final AtomicInteger stateVersion = new AtomicInteger();
    @Getter
    private volatile int actionCount;
    @Getter
    private volatile MPBoard board;

    public MPRoom(String roomId, String hostName, int maxPlayers) {
        this(roomId, hostName, maxPlayers, MPMatchRecorder.NOOP);
    }

    public MPRoom(String roomId, String hostName, int maxPlayers, MPMatchRecorder recorder) {
        super(roomId, hostName);
        if (maxPlayers < MIN_PLAYERS || maxPlayers > MAX_PLAYERS) {
            throw new IllegalArgumentException("大富翁房间容量必须 2-8: " + maxPlayers);
        }
        this.maxPlayers = maxPlayers;
        this.recorder = recorder == null ? MPMatchRecorder.NOOP : recorder;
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
        return startGame(playerName, new Random().nextLong());
    }

    /** 可注入 seed 的开局（测试/复盘用）。 */
    public synchronized StartResult startGame(String playerName, long seed) {
        if (getHostName() == null || !getHostName().equals(playerName)) return StartResult.NOT_HOST;
        if (getStatus() != RoomStatus.WAITING) return StartResult.NOT_WAITING;
        if (seats.size() < MIN_PLAYERS) return StartResult.NOT_ENOUGH_PLAYERS;
        this.seed = seed;
        this.board = MPBoard.deal(new TreeMap<>(seats), seed);
        this.status = RoomStatus.PLAYING;
        this.actionCount = 0;
        try {
            recorder.onStart(this, seed, seats.size(), playerRefs());
        } catch (Exception e) {
            log.error("房间 {} 开局落库失败（对局不受影响）: {}", getRoomId(), e.getMessage(), e);
        }
        touch();
        log.info("房间 {} 开局: {} 人, seed={}", getRoomId(), seats.size(), seed);
        return StartResult.SUCCESS;
    }

    // ---- 对局动作（串行）----

    public synchronized Outcome roll(String playerName) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        int seat = seatOf(playerName);
        Outcome result = board.roll(seat);
        if (result.ok()) onActionSuccess("ROLL", seat, "{}");
        return result;
    }

    public synchronized Outcome buy(String playerName) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        int seat = seatOf(playerName);
        Integer tileAtDecision = board.pendingBuyIndex();
        Outcome result = board.buy(seat);
        if (result.ok()) onActionSuccess("BUY", seat, "{\"tile\":" + tileAtDecision + "}");
        return result;
    }

    public synchronized Outcome pass(String playerName) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        int seat = seatOf(playerName);
        Outcome result = board.pass(seat);
        if (result.ok()) onActionSuccess("PASS", seat, "{}");
        return result;
    }

    public synchronized Outcome build(String playerName, Integer tileIndex) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        if (tileIndex == null) return Outcome.rejected("INVALID_TILE");
        int seat = seatOf(playerName);
        Outcome result = board.build(seat, tileIndex);
        if (result.ok()) onActionSuccess("BUILD", seat, "{\"tile\":" + tileIndex + "}");
        return result;
    }

    public synchronized Outcome useGetOutCard(String playerName) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        int seat = seatOf(playerName);
        Outcome result = board.useGetOutCard(seat);
        if (result.ok()) onActionSuccess("USE_GET_OUT_CARD", seat, "{}");
        return result;
    }

    public synchronized Outcome payJailFine(String playerName) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        int seat = seatOf(playerName);
        Outcome result = board.payJailFine(seat);
        if (result.ok()) onActionSuccess("PAY_JAIL_FINE", seat, "{}");
        return result;
    }

    public synchronized Outcome endTurn(String playerName) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        int seat = seatOf(playerName);
        Outcome result = board.endTurn(seat);
        if (result.ok()) onActionSuccess("END_TURN", seat, "{}");
        return result;
    }

    private Outcome requirePlaying(String playerName) {
        if (board == null || getStatus() != RoomStatus.PLAYING) return Outcome.rejected("NOT_PLAYING");
        if (seatOf(playerName) == null) return Outcome.rejected("NOT_IN_GAME");
        return new Outcome(true, null, null);
    }

    /** 成功动作统一收尾：计数、落行动日志、判定终局。 */
    private void onActionSuccess(String actionType, int seatNo, String paramsJson) {
        actionCount++;
        logAction(actionType, seatNo, paramsJson);
        finishIfNeeded();
        touch();
    }

    private void finishIfNeeded() {
        if (board == null || !board.isFinished()) return;
        if (getStatus() == RoomStatus.FINISHED) return;
        this.status = RoomStatus.FINISHED;
        try {
            recorder.onFinish(this, board.rankings());
        } catch (Exception e) {
            log.error("房间 {} 终局落库失败（对局不受影响）: {}", getRoomId(), e.getMessage(), e);
        }
        log.info("房间 {} 终局，胜者座位 {}", getRoomId(), board.winnerSeatNo());
    }

    private void logAction(String actionType, int seatNo, String paramsJson) {
        int version = stateVersion.incrementAndGet();
        Long currentMatch = matchId;
        if (currentMatch == null) return;
        try {
            recorder.onAction(this, new MPActionLogBO(currentMatch, board.round(), seatNo,
                userIdOfSeat(seatNo), actionType, "srv-" + version, paramsJson, version));
        } catch (Exception e) {
            log.error("房间 {} 行动日志落库失败（对局不受影响）: {}", getRoomId(), e.getMessage(), e);
        }
    }

    // ---- 绑定与落库辅助 ----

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

    public long boundUserIdOf(String playerName) {
        Long bound = userIdByName.get(playerName);
        if (bound != null) return bound;
        Integer seat = seatOf(playerName);
        return seat == null ? 0L : -(long) seat;
    }

    public void adoptMatchId(Long matchId) {
        this.matchId = matchId;
    }

    public synchronized List<MPPlayerRef> playerRefs() {
        List<MPPlayerRef> refs = new ArrayList<>(seats.size());
        for (Map.Entry<Integer, String> e : seats.entrySet()) {
            refs.add(new MPPlayerRef(e.getKey(), e.getValue(), boundUserIdOf(e.getValue())));
        }
        return refs;
    }

    private long userIdOfSeat(int seatNo) {
        String name = seats.get(seatNo);
        return name == null ? -(long) seatNo : boundUserIdOf(name);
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

    public MPRoomVO toVO(String viewerName) {
        List<MPRoomVO.SeatVO> seatVOs = new ArrayList<>(maxPlayers);
        for (int no = 1; no <= maxPlayers; no++) {
            String name = seats.get(no);
            seatVOs.add(new MPRoomVO.SeatVO(no, name,
                name != null && isConnected(name), name != null && isAfk(name)));
        }
        return new MPRoomVO(getRoomId(), getHostName(), maxPlayers, getStatus(), seatVOs,
            seatOf(viewerName), afkPlayers());
    }

    /** 中立快照：大富翁信息全公开，群发即可。 */
    public synchronized MPSnapshotVO snapshot() {
        if (board == null) {
            return new MPSnapshotVO(getStatus().name(), "WAITING", 0, 0, null, null, null, "",
                Map.of(), List.of(), Map.of("chance", 0, "community", 0), null, null);
        }

        List<MPSnapshotVO.PlayerVO> players = new ArrayList<>(board.players().size());
        for (MPBoard.MPPlayer p : board.players()) {
            players.add(new MPSnapshotVO.PlayerVO(p.getSeatNo(), p.getName(),
                isConnected(p.getName()), isAfk(p.getName()), p.isAlive(), p.inJail(),
                p.getJailTurns(), p.getGetOutCards(), p.getCash(), p.getPosition(),
                board.netWorth(p), p.houses()));
        }

        List<MPSnapshotVO.RankVO> ranks = null;
        if (board.isFinished()) {
            ranks = board.rankings().stream()
                .map(r -> new MPSnapshotVO.RankVO(r.seatNo(), r.name(), r.score(), r.rank()))
                .toList();
        }

        Map<String, Integer> sizes = new LinkedHashMap<>();
        sizes.put("chance", board.chanceSize());
        sizes.put("community", board.communitySize());

        return new MPSnapshotVO(getStatus().name(), board.phase().name(), board.currentSeatNo(),
            board.round(), board.pendingBuyIndex(), board.lastD1() == 0 ? null : board.lastD1(),
            board.lastD2() == 0 ? null : board.lastD2(), board.lastMessage(),
            Map.copyOf(board.ownership()), players, sizes,
            ranks, board.winnerSeatNo() < 0 ? null : board.winnerSeatNo());
    }

    private Integer firstFreeSeat() {
        for (int no = 1; no <= maxPlayers; no++) {
            if (!seats.containsKey(no)) return no;
        }
        return null;
    }

    private static String json(String value) {
        String safe = value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
        return "\"" + safe + "\"";
    }
}
