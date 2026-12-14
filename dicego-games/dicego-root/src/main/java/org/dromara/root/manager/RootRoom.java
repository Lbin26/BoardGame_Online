package org.dromara.root.manager;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.enums.RoomStatus;
import org.dromara.game.common.room.GameRoom;
import org.dromara.root.domain.vo.RootRoomVO;
import org.dromara.root.domain.vo.RootSnapshotVO;
import org.dromara.root.engine.RootEngine;
import org.dromara.root.enums.RootAction;
import org.dromara.root.enums.RootFaction;
import org.dromara.root.service.RootActionLogBO;
import org.dromara.root.service.RootMatchRecorder;
import org.dromara.root.service.RootPlayerRef;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 茂林源记房间：4 个派系座位（入座即选派系）、房主开局、行动与回合推进。
 *
 * <p>对局状态委托给纯逻辑 {@link RootEngine}；本类只负责并发边界、房间状态与按收件人定制快照。
 */
@Slf4j
public class RootRoom extends GameRoom {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 4;

    public enum SeatResult { SUCCESS, NOT_WAITING, SEAT_TAKEN, FACTION_TAKEN, INVALID_FACTION, ROOM_FULL }

    public enum StartResult { SUCCESS, NOT_HOST, NOT_WAITING, NOT_ENOUGH_PLAYERS }

    @Getter
    private final int maxPlayers;

    /** seatNo → playerName（seatNo 与派系一一对应：1 猫 2 鹰 3 联盟 4 流浪者） */
    private final Map<Integer, String> seats = new HashMap<>();
    private final Map<Integer, Boolean> seatOnline = new HashMap<>();

    @Getter
    private volatile RootEngine engine;

    private final RootMatchRecorder recorder;
    private final Map<String, Long> userIdByName = new HashMap<>();
    private final AtomicInteger stateVersion = new AtomicInteger();
    private volatile Long matchId;

    public RootRoom(String roomId, String hostName, int maxPlayers) {
        this(roomId, hostName, maxPlayers, RootMatchRecorder.NOOP);
    }

    public RootRoom(String roomId, String hostName, int maxPlayers, RootMatchRecorder recorder) {
        super(roomId, hostName);
        if (maxPlayers < MIN_PLAYERS || maxPlayers > MAX_PLAYERS) {
            throw new IllegalArgumentException("茂林源记房间容量必须 2-4: " + maxPlayers);
        }
        this.maxPlayers = maxPlayers;
        this.recorder = recorder == null ? RootMatchRecorder.NOOP : recorder;
    }

    // ---- 座位（派系） ----

    /** factionCode 可空：为空则自动占用第一个空派系 */
    public synchronized SeatResult takeSeat(String playerName, String factionCode) {
        if (getStatus() != RoomStatus.WAITING) return SeatResult.NOT_WAITING;

        RootFaction faction;
        if (factionCode == null || factionCode.isBlank()) {
            faction = firstFreeFaction();
            if (faction == null) return SeatResult.ROOM_FULL;
        } else {
            faction = RootFaction.ofCode(factionCode);
            if (faction == null || faction.getSeatNo() > maxPlayers) return SeatResult.INVALID_FACTION;
        }

        // 换座：先移除本人旧座位（幂等）
        Integer oldSeat = seatOf(playerName);
        if (oldSeat != null) {
            seats.remove(oldSeat);
            seatOnline.remove(oldSeat);
        }

        String occupied = seats.get(faction.getSeatNo());
        if (occupied != null && !occupied.equals(playerName)) return SeatResult.SEAT_TAKEN;

        seats.put(faction.getSeatNo(), playerName);
        seatOnline.put(faction.getSeatNo(), isConnected(playerName));
        touch();
        log.info("房间 {} 入座: {} -> {}（{}/{}）", getRoomId(), playerName,
            faction.getName(), seats.size(), maxPlayers);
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

    // ---- 对局 ----

    public synchronized StartResult startGame(String playerName) {
        if (getHostName() == null || !getHostName().equals(playerName)) return StartResult.NOT_HOST;
        if (getStatus() != RoomStatus.WAITING) return StartResult.NOT_WAITING;
        if (seats.size() < MIN_PLAYERS) return StartResult.NOT_ENOUGH_PLAYERS;

        long seed = new Random().nextLong();
        RootEngine fresh = new RootEngine(seed);
        fresh.startGame(seatMap());
        this.engine = fresh;
        this.status = RoomStatus.PLAYING;
        this.stateVersion.set(0);
        try {
            recorder.onStart(this, seed, seats.size(), playerRefs());
        } catch (Exception e) {
            log.error("房间 {} 开局落库失败（对局不受影响）: {}", getRoomId(), e.getMessage(), e);
        }
        touch();
        log.info("房间 {} 开局: {} 人, seed={}", getRoomId(), seats.size(), seed);
        return StartResult.SUCCESS;
    }

    public synchronized RootEngine.ActionResult act(String playerName, RootAction action,
                                                     RootEngine.ActionParams params) {
        RootEngine current = engine;
        if (current == null || getStatus() != RoomStatus.PLAYING) return RootEngine.ActionResult.NOT_PLAYING;
        RootEngine.ActionResult result = current.act(playerName, action, params);
        if (result == RootEngine.ActionResult.SUCCESS) {
            Integer seat = seatOf(playerName);
            RootEngine.ActionParams p = params == null ? RootEngine.ActionParams.NONE : params;
            String json = "{\"action\":\"" + action.name() + "\",\"target\":" + p.targetSeatNo()
                + ",\"clearing\":\"" + ns(p.clearingId()) + "\",\"to\":\"" + ns(p.targetClearingId())
                + "\",\"card\":\"" + ns(p.cardKey()) + "\",\"count\":" + p.count() + "}";
            logAction(action.name(), seat == null ? 0 : seat, json);
            finishIfNeeded();
            touch();
        }
        return result;
    }

    /** 开局布置：服务端校验决策者，成功后写日志并广播 */
    public synchronized RootEngine.SetupResult setupChoice(String playerName, RootEngine.SetupChoice choice) {
        RootEngine current = engine;
        if (current == null || getStatus() != RoomStatus.PLAYING) return RootEngine.SetupResult.NOT_SETUP;
        RootEngine.SetupResult result = current.setupChoice(playerName, choice);
        if (result == RootEngine.SetupResult.SUCCESS) {
            Integer seat = seatOf(playerName);
            RootEngine.SetupChoice c = choice == null ? RootEngine.SetupChoice.NONE : choice;
            String json = "{\"clearing\":\"" + ns(c.clearingId()) + "\",\"building\":\"" + ns(c.buildingType())
                + "\",\"leader\":\"" + ns(c.leaderKey()) + "\",\"vagabond\":\"" + ns(c.vagabondKey()) + "\"}";
            logAction("SETUP_CHOICE", seat == null ? 0 : seat, json);
            touch();
        }
        return result;
    }

    private static String ns(String s) {
        return s == null ? "" : s;
    }

    public synchronized boolean endTurn(String playerName) {
        RootEngine current = engine;
        if (current == null || getStatus() != RoomStatus.PLAYING) return false;
        boolean ok = current.endTurn(playerName);
        if (ok) touch();
        return ok;
    }

    /** 确认当前黎明/夜晚；全员确认后引擎才会推进到下一段 */
    public synchronized RootEngine.ConfirmResult confirmStep(String playerName) {
        RootEngine current = engine;
        if (current == null || getStatus() != RoomStatus.PLAYING) return RootEngine.ConfirmResult.NOT_ALLOWED;
        RootEngine.ConfirmResult result = current.confirmStep(playerName);
        if (result == RootEngine.ConfirmResult.SUCCESS) {
            finishIfNeeded();
            touch();
        }
        return result;
    }

    private void finishIfNeeded() {
        RootEngine current = engine;
        if (current != null && current.phase() == RootEngine.Phase.FINISHED
            && getStatus() == RoomStatus.PLAYING) {
            this.status = RoomStatus.FINISHED;
            try {
                recorder.onFinish(this, current.rankings());
            } catch (Exception e) {
                log.error("房间 {} 终局落库失败（对局不受影响）: {}", getRoomId(), e.getMessage(), e);
            }
            log.info("房间 {} 终局", getRoomId());
        }
    }

    // ---- 对局落库 ----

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

    public Long getMatchId() {
        return matchId;
    }

    public synchronized List<RootPlayerRef> playerRefs() {
        List<RootPlayerRef> refs = new ArrayList<>();
        for (Map.Entry<Integer, String> e : seats.entrySet()) {
            RootFaction f = RootFaction.ofSeat(e.getKey());
            refs.add(new RootPlayerRef(e.getKey(), e.getValue(),
                f == null ? "" : f.name(), boundUserIdOf(e.getValue())));
        }
        return refs;
    }

    private void logAction(String actionType, int seatNo, String paramsJson) {
        int version = stateVersion.incrementAndGet();
        Long currentMatch = matchId;
        if (currentMatch == null) return;
        RootEngine current = engine;
        try {
            recorder.onAction(this, new RootActionLogBO(currentMatch,
                current == null ? 0 : current.round(), seatNo,
                boundUserIdOf(seats.get(seatNo)), "srv-" + version,
                actionType, paramsJson, version));
        } catch (Exception e) {
            log.error("房间 {} 行动日志落库失败（对局不受影响）: {}", getRoomId(), e.getMessage(), e);
        }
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

    public List<String> seatOrder() {
        List<String> order = new ArrayList<>();
        for (int no = 1; no <= maxPlayers; no++) {
            String name = seats.get(no);
            if (name != null) order.add(name);
        }
        return order;
    }

    /** 真实座位号 → 玩家名，稀疏入座时保留原座位号（=派系），避免开局错配 */
    public Map<Integer, String> seatMap() {
        Map<Integer, String> map = new LinkedHashMap<>();
        for (int no = 1; no <= maxPlayers; no++) {
            String name = seats.get(no);
            if (name != null) map.put(no, name);
        }
        return map;
    }

    public int seatedCount() {
        return seats.size();
    }

    public long eventSeq() {
        RootEngine current = engine;
        return current == null ? 0 : current.eventSeq();
    }

    public RootRoomVO toVO(String viewerName) {
        List<RootRoomVO.SeatVO> seatVOs = new ArrayList<>(maxPlayers);
        for (int no = 1; no <= maxPlayers; no++) {
            RootFaction f = RootFaction.ofSeat(no);
            String name = seats.get(no);
            seatVOs.add(new RootRoomVO.SeatVO(no,
                f == null ? "" : f.name(),
                f == null ? "" : f.getName(),
                f == null ? "" : f.getColor(),
                name, name != null && isConnected(name), name != null && isAfk(name)));
        }
        return new RootRoomVO(getRoomId(), getHostName(), maxPlayers, getStatus(), seatVOs,
            seatOf(viewerName), afkPlayers());
    }

    public synchronized RootSnapshotVO snapshot(String viewerName) {
        RootEngine current = engine;
        if (current == null) return RootSnapshotVO.waiting();
        return current.snapshot(viewerName, this::isConnected, this::isAfk);
    }

    private RootFaction firstFreeFaction() {
        for (int no = 1; no <= maxPlayers; no++) {
            if (!seats.containsKey(no)) return RootFaction.ofSeat(no);
        }
        return null;
    }
}
