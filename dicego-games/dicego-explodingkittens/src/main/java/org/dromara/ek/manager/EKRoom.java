package org.dromara.ek.manager;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.dromara.ek.domain.EKCard;
import org.dromara.ek.domain.vo.EKRoomVO;
import org.dromara.ek.domain.vo.EKSnapshotVO;
import org.dromara.ek.engine.EKBoard;
import org.dromara.ek.engine.EKBoard.Event;
import org.dromara.ek.engine.EKBoard.Outcome;
import org.dromara.ek.engine.EKBoard.Rank;
import org.dromara.ek.service.EKActionLogBO;
import org.dromara.ek.service.EKMatchRecorder;
import org.dromara.ek.service.EKPlayerRef;
import org.dromara.game.common.enums.RoomStatus;
import org.dromara.game.common.room.GameRoom;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 爆炸猫房间：座位（2-5）、房主开局、动作串行结算（房间级锁），落库失败 try/catch 兜底。
 *
 * <p><b>隐藏信息约定</b>：{@link #snapshot(String)} 按 viewer 定制——本人手牌完整可见，
 * 其他人只有 cardCount、hand 恒为 null。WS 广播必须按收件人调用本方法，绝不群发同一快照。
 */
@Slf4j
public class EKRoom extends GameRoom {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 5;

    public enum SeatResult { SUCCESS, NOT_WAITING, SEAT_TAKEN, ROOM_FULL, INVALID_SEAT }
    public enum StartResult { SUCCESS, NOT_HOST, NOT_WAITING, NOT_ENOUGH_PLAYERS }

    @Getter
    private final int maxPlayers;
    private final EKMatchRecorder recorder;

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
    private volatile EKBoard board;

    public EKRoom(String roomId, String hostName, int maxPlayers) {
        this(roomId, hostName, maxPlayers, EKMatchRecorder.NOOP);
    }

    public EKRoom(String roomId, String hostName, int maxPlayers, EKMatchRecorder recorder) {
        super(roomId, hostName);
        if (maxPlayers < MIN_PLAYERS || maxPlayers > MAX_PLAYERS) {
            throw new IllegalArgumentException("爆炸猫房间容量必须 2-5: " + maxPlayers);
        }
        this.maxPlayers = maxPlayers;
        this.recorder = recorder == null ? EKMatchRecorder.NOOP : recorder;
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
        this.board = EKBoard.deal(new TreeMap<>(seats), seed);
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

    public synchronized Outcome playAction(String playerName, String cardId) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        int seat = seatOf(playerName);
        Outcome result = board.playAction(seat, cardId);
        if (result.ok()) {
            onActionSuccess("PLAY_ACTION", seat, "{\"cardId\":" + json(cardId) + "}");
        }
        return result;
    }

    public synchronized Outcome playCombo(String playerName, List<String> cardIds, Integer targetSeatNo) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        if (targetSeatNo == null) return Outcome.rejected("INVALID_TARGET");
        int seat = seatOf(playerName);
        Outcome result = board.playCombo(seat, cardIds, targetSeatNo);
        if (result.ok()) {
            String ids = cardIds == null ? "" : String.join(",", cardIds);
            onActionSuccess("PLAY_COMBO", seat, "{\"cardIds\":" + json(ids)
                + ",\"targetSeatNo\":" + targetSeatNo + ",\"combo\":" + json(result.event().effect()) + "}");
        }
        return result;
    }

    public synchronized Outcome endTurn(String playerName) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        int seat = seatOf(playerName);
        Outcome result = board.endTurn(seat);
        if (result.ok()) {
            Event e = result.event();
            onActionSuccess("END_TURN", seat, "{\"drawnCards\":" + e.drawnCards()
                + ",\"effect\":" + json(e.effect()) + ",\"nextSeatNo\":" + e.nextSeatNo() + "}");
        }
        return result;
    }

    public synchronized Outcome defuse(String playerName, String defuseCardId, Integer position) {
        Outcome outcome = requirePlaying(playerName);
        if (!outcome.ok()) return outcome;
        if (position == null) return Outcome.rejected("INVALID_POSITION");
        int seat = seatOf(playerName);
        Outcome result = board.defuse(seat, defuseCardId, position);
        if (result.ok()) {
            onActionSuccess("DEFUSE", seat, "{\"defuseCardId\":" + json(defuseCardId)
                + ",\"position\":" + position + "}");
        }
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
            recorder.onAction(this, new EKActionLogBO(currentMatch, actionCount, seatNo,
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

    public synchronized List<EKPlayerRef> playerRefs() {
        List<EKPlayerRef> refs = new ArrayList<>(seats.size());
        for (Map.Entry<Integer, String> e : seats.entrySet()) {
            refs.add(new EKPlayerRef(e.getKey(), e.getValue(), boundUserIdOf(e.getValue())));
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

    public EKRoomVO toVO(String viewerName) {
        List<EKRoomVO.SeatVO> seatVOs = new ArrayList<>(maxPlayers);
        for (int no = 1; no <= maxPlayers; no++) {
            String name = seats.get(no);
            seatVOs.add(new EKRoomVO.SeatVO(no, name,
                name != null && isConnected(name), name != null && isAfk(name)));
        }
        return new EKRoomVO(getRoomId(), getHostName(), maxPlayers, getStatus(), seatVOs,
            seatOf(viewerName), afkPlayers());
    }

    /** 个性化快照：本人手牌完整，他人只有 cardCount、hand 为 null。 */
    public synchronized EKSnapshotVO snapshot(String viewerName) {
        if (board == null) {
            List<EKSnapshotVO.PlayerVO> players = new ArrayList<>();
            for (Map.Entry<Integer, String> e : seats.entrySet()) {
                String name = e.getValue();
                players.add(new EKSnapshotVO.PlayerVO(e.getKey(), name,
                    isConnected(name), isAfk(name), true, 0, null));
            }
            return new EKSnapshotVO(getStatus().name(), "WAITING", null, 1, null, false, 0,
                players, null, null);
        }

        Integer viewerSeat = viewerName == null ? null : seatOf(viewerName);
        List<EKSnapshotVO.PlayerVO> players = new ArrayList<>(board.players().size());
        for (EKBoard.EKPlayer p : board.players()) {
            List<EKSnapshotVO.CardVO> hand = null;
            if (viewerSeat != null && viewerSeat.intValue() == p.getSeatNo()) {
                hand = p.hand().stream().map(this::cardVO).toList();
            }
            players.add(new EKSnapshotVO.PlayerVO(p.getSeatNo(), p.getName(),
                isConnected(p.getName()), isAfk(p.getName()), p.isAlive(), p.handSize(), hand));
        }

        List<EKSnapshotVO.RankVO> ranks = null;
        if (board.isFinished()) {
            ranks = board.rankings().stream()
                .map(r -> new EKSnapshotVO.RankVO(r.seatNo(), r.name(), r.score(), r.rank()))
                .toList();
        }

        Integer pendingExplode = board.pendingExplodeSeat();
        boolean myPendingExplode = pendingExplode != null && viewerSeat != null
            && pendingExplode.intValue() == viewerSeat.intValue();
        return new EKSnapshotVO(getStatus().name(), board.phase().name(), board.currentSeatNo(),
            board.pendingDrawCount(), pendingExplode, myPendingExplode, board.drawPileSize(),
            players, ranks, board.winnerSeatNo() < 0 ? null : board.winnerSeatNo());
    }

    private EKSnapshotVO.CardVO cardVO(EKCard card) {
        return card == null ? null : new EKSnapshotVO.CardVO(card.cardId(), card.type().name(),
            card.catKind() == null ? "" : card.catKind());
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
