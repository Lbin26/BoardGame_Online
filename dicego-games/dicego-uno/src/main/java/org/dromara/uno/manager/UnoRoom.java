package org.dromara.uno.manager;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.enums.RoomStatus;
import org.dromara.game.common.room.GameRoom;
import org.dromara.uno.domain.UnoCard;
import org.dromara.uno.domain.UnoCard.Color;
import org.dromara.uno.domain.vo.UnoRoomVO;
import org.dromara.uno.domain.vo.UnoSnapshotVO;
import org.dromara.uno.engine.UnoBoard;
import org.dromara.uno.engine.UnoBoard.Event;
import org.dromara.uno.engine.UnoBoard.Outcome;
import org.dromara.uno.engine.UnoBoard.Rank;
import org.dromara.uno.service.UnoActionLogBO;
import org.dromara.uno.service.UnoMatchRecorder;
import org.dromara.uno.service.UnoPlayerRef;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * UNO 房间：座位（2-6）、房主开局、出牌/抽牌/喊 UNO 的串行结算（房间级锁），
 * 落库失败一律 try/catch 兜底，不影响对局。
 *
 * <p><b>隐藏信息约定</b>：{@link #snapshot(String)} 按 viewer 定制——本人手牌完整可见，
 * 其他人只有 cardCount（张数），hand 恒为 null。WS 广播必须按收件人调用本方法
 * （见 UnoWebSocketHandler#broadcastState），绝不群发同一份快照。
 */
@Slf4j
public class UnoRoom extends GameRoom {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 6;

    public enum SeatResult { SUCCESS, NOT_WAITING, SEAT_TAKEN, ROOM_FULL, INVALID_SEAT }

    public enum StartResult { SUCCESS, NOT_HOST, NOT_WAITING, NOT_ENOUGH_PLAYERS }

    @Getter
    private final int maxPlayers;

    private final UnoMatchRecorder recorder;

    private final TreeMap<Integer, String> seats = new TreeMap<>();

    private final Map<Integer, Boolean> seatOnline = new HashMap<>();

    /** 玩家名 → sys_user.user_id（REST 建/坐时按 token 绑定，未绑定视为游客） */
    private final Map<String, Long> userIdByName = new HashMap<>();

    @Getter
    private volatile Long matchId;

    @Getter
    private volatile long seed;

    /** 状态版本号（action_log.state_version，每次成功动作 +1） */
    private final AtomicInteger stateVersion = new AtomicInteger();

    /** 本局成功动作数（action_log.round_no 与 game_match.total_rounds 的口径） */
    @Getter
    private volatile int actionCount;

    @Getter
    private volatile UnoBoard board;

    public UnoRoom(String roomId, String hostName, int maxPlayers) {
        this(roomId, hostName, maxPlayers, UnoMatchRecorder.NOOP);
    }

    public UnoRoom(String roomId, String hostName, int maxPlayers, UnoMatchRecorder recorder) {
        super(roomId, hostName);
        if (maxPlayers < MIN_PLAYERS || maxPlayers > MAX_PLAYERS) {
            throw new IllegalArgumentException("UNO 房间容量必须 2-6: " + maxPlayers);
        }
        this.maxPlayers = maxPlayers;
        this.recorder = recorder == null ? UnoMatchRecorder.NOOP : recorder;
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
        this.board = UnoBoard.deal(new TreeMap<>(seats), seed);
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

    // ---- 对局动作（串行） ----

    /** 出牌：字符串颜色在房间侧解析，引擎负责规则与效果。 */
    public synchronized Outcome playCard(String playerName, String cardId, String chosenColor, boolean calledUno) {
        if (board == null || getStatus() != RoomStatus.PLAYING) return Outcome.rejected("NOT_PLAYING");
        Integer seat = seatOf(playerName);
        if (seat == null) return Outcome.rejected("NOT_IN_GAME");

        Color color = parseColor(chosenColor);
        Outcome outcome = board.playCard(seat, cardId, color, calledUno);
        if (outcome.ok()) {
            actionCount++;
            Event event = outcome.event();
            logAction("PLAY_CARD", seat, playParams(cardId, chosenColor, calledUno, event));
            // WILD 染色与抓喊窗口必须单独落 action_log（复盘口径）
            if (event.chosenColor() != null) {
                logAction("COLOR_CHOSEN", seat, "{\"color\":" + json(event.chosenColor().name())
                    + ",\"cardId\":" + json(cardId) + "}");
            }
            if (event.unoWindowOpened()) {
                logAction("UNO_WINDOW", seat, "{\"deadlineMs\":" + event.unoWindowDeadlineMs() + "}");
            }
            if (event.unoCalled()) {
                logAction("CALL_UNO", seat, "{\"seatNo\":" + seat + ",\"remaining\":1}");
            }
            finishIfNeeded();
            touch();
        }
        return outcome;
    }

    public synchronized Outcome draw(String playerName) {
        if (board == null || getStatus() != RoomStatus.PLAYING) return Outcome.rejected("NOT_PLAYING");
        Integer seat = seatOf(playerName);
        if (seat == null) return Outcome.rejected("NOT_IN_GAME");

        Outcome outcome = board.draw(seat);
        if (outcome.ok()) {
            actionCount++;
            logAction("DRAW", seat, "{\"drawnCards\":1,\"nextSeatNo\":" + outcome.event().nextSeatNo() + "}");
            touch();
        }
        return outcome;
    }

    public synchronized Outcome callUno(String playerName) {
        if (board == null || getStatus() != RoomStatus.PLAYING) return Outcome.rejected("NOT_PLAYING");
        Integer seat = seatOf(playerName);
        if (seat == null) return Outcome.rejected("NOT_IN_GAME");

        Outcome outcome = board.callUno(seat);
        if (outcome.ok()) {
            actionCount++;
            logAction("CALL_UNO", seat, "{\"seatNo\":" + seat + ",\"remaining\":1}");
            touch();
        }
        return outcome;
    }

    /** 抓喊：窗口结束后，其他玩家可抓忘喊 UNO 的玩家，罚其 2 张。 */
    public synchronized Outcome catchUno(String playerName) {
        if (board == null || getStatus() != RoomStatus.PLAYING) return Outcome.rejected("NOT_PLAYING");
        Integer seat = seatOf(playerName);
        if (seat == null) return Outcome.rejected("NOT_IN_GAME");

        Outcome outcome = board.catchUno(seat);
        if (outcome.ok()) {
            actionCount++;
            Event event = outcome.event();
            logAction("CATCH_UNO", seat, "{\"catcherSeatNo\":" + seat
                + ",\"targetSeatNo\":" + event.penaltySeatNo()
                + ",\"cards\":" + event.penaltyCards() + "}");
            logAction("UNO_PENALTY", event.penaltySeatNo(), "{\"cards\":" + event.penaltyCards()
                + ",\"reason\":\"UNO_CAUGHT\",\"catcherSeatNo\":" + seat + "}");
            touch();
        }
        return outcome;
    }

    /** 终局：状态置 FINISHED，只落一次名次。 */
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
            recorder.onAction(this, new UnoActionLogBO(currentMatch, actionCount, seatNo,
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

    public synchronized List<UnoPlayerRef> playerRefs() {
        List<UnoPlayerRef> refs = new ArrayList<>(seats.size());
        for (Map.Entry<Integer, String> e : seats.entrySet()) {
            refs.add(new UnoPlayerRef(e.getKey(), e.getValue(), boundUserIdOf(e.getValue())));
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

    public UnoRoomVO toVO(String viewerName) {
        List<UnoRoomVO.SeatVO> seatVOs = new ArrayList<>(maxPlayers);
        for (int no = 1; no <= maxPlayers; no++) {
            String name = seats.get(no);
            seatVOs.add(new UnoRoomVO.SeatVO(no, name,
                name != null && isConnected(name),
                name != null && isAfk(name)));
        }
        return new UnoRoomVO(getRoomId(), getHostName(), maxPlayers, getStatus(), seatVOs,
            seatOf(viewerName), afkPlayers());
    }

    /**
     * 个性化快照：<b>本人手牌完整，他人只有 cardCount、hand 为 null</b>。
     * viewerName 为 null（旁观者/中立广播）时所有玩家都看不到手牌。
     */
    public synchronized UnoSnapshotVO snapshot(String viewerName) {
        if (board == null) {
            List<UnoSnapshotVO.PlayerVO> players = new ArrayList<>();
            for (Map.Entry<Integer, String> e : seats.entrySet()) {
                String name = e.getValue();
                players.add(new UnoSnapshotVO.PlayerVO(e.getKey(), name,
                    isConnected(name), isAfk(name), 0, null));
            }
            return new UnoSnapshotVO(getStatus().name(), null, null, 1, null, 0, 0,
                players, null, null, 0, null);
        }

        Integer viewerSeat = viewerName == null ? null : seatOf(viewerName);
        List<UnoSnapshotVO.PlayerVO> players = new ArrayList<>(board.players().size());
        for (UnoBoard.UnoPlayer p : board.players()) {
            // 关键：只有 viewer 自己的 hand 非 null，其余玩家绝不携带具体牌
            List<UnoSnapshotVO.CardVO> hand = null;
            if (viewerSeat != null && viewerSeat.intValue() == p.getSeatNo()) {
                hand = p.hand().stream().map(this::cardVO).toList();
            }
            players.add(new UnoSnapshotVO.PlayerVO(p.getSeatNo(), p.getName(),
                isConnected(p.getName()), isAfk(p.getName()), p.handSize(), hand));
        }

        List<UnoSnapshotVO.RankVO> ranks = null;
        if (board.isFinished()) {
            ranks = board.rankings().stream()
                .map(r -> new UnoSnapshotVO.RankVO(r.seatNo(), r.name(), r.handScore(), r.score(), r.rank()))
                .toList();
        }

        UnoSnapshotVO.UnoWindowVO pendingUno = board.hasPendingUno()
            ? new UnoSnapshotVO.UnoWindowVO(board.pendingUnoSeat(), board.pendingUnoDeadlineMs())
            : null;
        return new UnoSnapshotVO(getStatus().name(), board.currentSeatNo(), board.currentColor(),
            board.direction(), cardVO(board.topCard()), board.drawPileSize(), board.discardPileSize(),
            players, ranks, board.winnerSeatNo() < 0 ? null : board.winnerSeatNo(), board.winnerScore(), pendingUno);
    }

    private UnoSnapshotVO.CardVO cardVO(UnoCard card) {
        return card == null ? null : new UnoSnapshotVO.CardVO(card.cardId(), card.color().name(),
            card.type().name(), card.number(), card.points());
    }

    private Color parseColor(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Color.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String playParams(String cardId, String chosenColor, boolean calledUno, Event event) {
        return "{\"cardId\":" + json(cardId)
            + ",\"chosenColor\":" + (chosenColor == null ? "null" : json(chosenColor))
            + ",\"calledUno\":" + calledUno
            + ",\"effect\":" + json(event.effect())
            + ",\"drawnCards\":" + event.drawnCards()
            + ",\"penaltyCards\":" + event.penaltyCards()
            + ",\"nextSeatNo\":" + event.nextSeatNo()
            + ",\"gameOver\":" + event.gameOver() + "}";
    }

    private static String json(String value) {
        String safe = value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
        return "\"" + safe + "\"";
    }

    private Integer firstFreeSeat() {
        for (int no = 1; no <= maxPlayers; no++) {
            if (!seats.containsKey(no)) return no;
        }
        return null;
    }
}
