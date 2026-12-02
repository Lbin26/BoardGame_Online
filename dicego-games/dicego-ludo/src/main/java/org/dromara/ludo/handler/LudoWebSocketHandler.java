package org.dromara.ludo.handler;

import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.domain.vo.GameMessage;
import org.dromara.game.common.enums.GameMessageType;
import org.dromara.game.common.room.GameRoomManager;
import org.dromara.game.common.util.MessageTypeParser;
import org.dromara.game.common.ws.AbstractGameWebSocketHandler;
import org.dromara.ludo.engine.LudoBoard;
import org.dromara.ludo.enums.LudoMessageType;
import org.dromara.ludo.manager.LudoRoom;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 飞行棋 WS 处理器。客户端上行 START_GAME / ROLL / SELECT_PIECE，
 * 动作参数一律从 {@code node.path("payload")} 取（项目踩过的坑：不要读根节点）。
 */
@Slf4j
@Component
public class LudoWebSocketHandler extends AbstractGameWebSocketHandler<LudoRoom> {

    public LudoWebSocketHandler(GameRoomManager<LudoRoom> roomManager) {
        super(roomManager);
    }

    @Override
    protected Map<String, Object> selfSyncPayload(LudoRoom room, String playerName) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("room", room.toVO(playerName));
        payload.put("snapshot", room.snapshot(playerName));
        return payload;
    }

    @Override
    protected Map<String, Object> joinBroadcastPayload(LudoRoom room, String playerName) {
        return Map.of("room", room.toVO(null));
    }

    @Override
    protected String describeSeat(LudoRoom room, String playerName) {
        Integer seat = room.seatOf(playerName);
        return seat == null ? "旁观" : "座位 " + seat + "(" + LudoBoard.colorOf(seat) + ")";
    }

    @Override
    protected void handleGameMessage(WebSocketSession session, LudoRoom room, String roomId,
                                     String playerName, String type, JsonNode node) {
        LudoMessageType msgType = MessageTypeParser.parse(LudoMessageType.class, type).orElse(null);
        if (msgType == null) return;
        // 动作字段只在 payload 下，根节点没有这些字段
        JsonNode payload = node.path("payload");
        switch (msgType) {
            case START_GAME -> handleStartGame(session, room, roomId, playerName);
            case ROLL -> handleRoll(session, room, roomId, playerName);
            case SELECT_PIECE -> handleSelectPiece(session, room, roomId, playerName, payload);
            default -> { /* 下行类型 */ }
        }
    }

    private void handleStartGame(WebSocketSession session, LudoRoom room, String roomId, String playerName) {
        LudoRoom.StartResult result = room.startGame(playerName);
        if (result != LudoRoom.StartResult.SUCCESS) {
            String message = switch (result) {
                case NOT_HOST -> "只有房主可以开局";
                case NOT_WAITING -> "对局已在进行中";
                case NOT_ENOUGH_PLAYERS -> "至少 2 名玩家入座才能开局";
                default -> "无法开局";
            };
            sendReject(session, roomId, "START_GAME", result.name(), message);
            return;
        }
        // 必须按收件人定制：room.toVO(null) 的 mySeatNo 为空，前端会失去"我是几号位"
        broadcastPersonalized(roomId, name -> GameMessage.of(GameMessageType.GAME_START, roomId, playerName,
            Map.of("room", room.toVO(name), "seatOrder", room.seatOrder())));
        broadcastState(roomId, room);
    }

    private void handleRoll(WebSocketSession session, LudoRoom room, String roomId, String playerName) {
        Integer seat = room.seatOf(playerName);
        if (seat == null) {
            sendReject(session, roomId, "ROLL", "NOT_IN_GAME", "你还没有入座");
            return;
        }
        LudoBoard.Outcome outcome = room.roll(playerName);
        if (!outcome.ok()) {
            sendReject(session, roomId, "ROLL", outcome.reason(), outcome.event());
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("seatNo", outcome.seatNo());
        payload.put("dice", outcome.dice());
        payload.put("extraRoll", outcome.extraRoll());
        payload.put("skipped", outcome.skipped());
        payload.put("nextSeatNo", outcome.nextSeatNo());
        payload.put("event", outcome.event());
        broadcast(roomId, GameMessage.of(LudoMessageType.DICE_RESULT, roomId, "system", payload));
        broadcastState(roomId, room);
        broadcastGameOverIfFinished(roomId, room);
    }

    private void handleSelectPiece(WebSocketSession session, LudoRoom room, String roomId, String playerName,
                                   JsonNode payload) {
        Integer seat = room.seatOf(playerName);
        if (seat == null) {
            sendReject(session, roomId, "SELECT_PIECE", "NOT_IN_GAME", "你还没有入座");
            return;
        }
        int pieceId = payload.path("pieceId").asInt(-1);
        if (pieceId < 0 || pieceId >= LudoBoard.PIECES_PER_PLAYER) {
            sendReject(session, roomId, "SELECT_PIECE", "INVALID_PIECE", "请选择自己的棋子（0-3）");
            return;
        }
        LudoBoard.Outcome outcome = room.selectPiece(playerName, pieceId);
        if (!outcome.ok()) {
            sendReject(session, roomId, "SELECT_PIECE", outcome.reason(), outcome.event());
            return;
        }
        broadcastMoveResult(roomId, outcome);
        if (!outcome.captures().isEmpty()) {
            Map<String, Object> captured = new LinkedHashMap<>();
            captured.put("seatNo", outcome.seatNo());
            captured.put("pieceId", outcome.pieceId());
            captured.put("captures", outcome.captures());
            broadcast(roomId, GameMessage.of(LudoMessageType.PIECE_CAPTURED, roomId, "system", captured));
        }
        broadcastState(roomId, room);
        broadcastGameOverIfFinished(roomId, room);
    }

    // ---- 下行广播 ----

    public void broadcastState(String roomId, LudoRoom room) {
        broadcast(roomId, GameMessage.of(LudoMessageType.STATE_SYNC, roomId, "system", room.snapshot(null)));
    }

    /** 座位变更中立广播（seatNo 为入座结果，起身时为 null），由 REST 入座/起身触发 */
    public void broadcastSeatChange(String roomId, String playerName, Integer seatNo) {
        LudoRoom room = getRoom(roomId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("room", room == null ? null : room.toVO(null));
        payload.put("seatNo", seatNo);
        payload.put("playerName", playerName);
        broadcast(roomId, GameMessage.of(GameMessageType.SEAT_CHANGED, roomId, playerName, payload));
    }

    private void broadcastMoveResult(String roomId, LudoBoard.Outcome outcome) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("seatNo", outcome.seatNo());
        payload.put("pieceId", outcome.pieceId());
        payload.put("dice", outcome.dice());
        if (outcome.move() != null) {
            LudoBoard.PieceMove move = outcome.move();
            payload.put("from", Map.of("state", move.fromState().name(),
                "trackPos", move.fromTrackPos(), "homePos", move.fromHomePos()));
            payload.put("to", Map.of("state", move.toState().name(),
                "trackPos", move.toTrackPos(), "homePos", move.toHomePos()));
        }
        payload.put("captures", outcome.captures());
        payload.put("extraRoll", outcome.extraRoll());
        payload.put("nextSeatNo", outcome.nextSeatNo());
        payload.put("event", outcome.event());
        broadcast(roomId, GameMessage.of(LudoMessageType.MOVE_RESULT, roomId, "system", payload));
    }

    private void broadcastGameOverIfFinished(String roomId, LudoRoom room) {
        if (room.getStatus() != org.dromara.game.common.enums.RoomStatus.FINISHED) return;
        LudoBoard board = room.getBoard();
        List<LudoBoard.Rank> rankings = room.getRankings();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rankings", rankings);
        payload.put("winnerSeatNo", board == null ? null : board.winnerSeatNo());
        broadcast(roomId, GameMessage.of(GameMessageType.GAME_OVER, roomId, "system", payload));
    }

    private void sendReject(WebSocketSession session, String roomId, String action, String reason, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", action);
        payload.put("reason", reason);
        payload.put("message", message);
        send(session, GameMessage.of(LudoMessageType.ACTION_REJECT, roomId, "system", payload));
    }
}
