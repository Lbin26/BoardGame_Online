package org.dromara.mp.handler;

import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.domain.vo.GameMessage;
import org.dromara.game.common.enums.GameMessageType;
import org.dromara.game.common.room.GameRoomManager;
import org.dromara.game.common.util.MessageTypeParser;
import org.dromara.game.common.ws.AbstractGameWebSocketHandler;
import org.dromara.mp.engine.MPBoard.Event;
import org.dromara.mp.engine.MPBoard.Outcome;
import org.dromara.mp.enums.MPMessageType;
import org.dromara.mp.manager.MPRoom;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 大富翁 WS 处理器。大富翁无隐藏手牌——现金/地产/建筑全公开，
 * STATE_SYNC 用中立快照群发即可，无需按收件人个性化。
 */
@Slf4j
@Component
public class MPWebSocketHandler extends AbstractGameWebSocketHandler<MPRoom> {

    public MPWebSocketHandler(GameRoomManager<MPRoom> roomManager) {
        super(roomManager);
    }

    @Override
    protected Map<String, Object> selfSyncPayload(MPRoom room, String playerName) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("room", room.toVO(playerName));
        payload.put("snapshot", room.snapshot());
        return payload;
    }

    @Override
    protected Map<String, Object> joinBroadcastPayload(MPRoom room, String playerName) {
        return Map.of("room", room.toVO(null));
    }

    @Override
    protected String describeSeat(MPRoom room, String playerName) {
        Integer seat = room.seatOf(playerName);
        return seat == null ? "旁观" : "座位 " + seat;
    }

    @Override
    protected void handleGameMessage(WebSocketSession session, MPRoom room, String roomId,
                                     String playerName, String type, JsonNode node) {
        MPMessageType msgType = MessageTypeParser.parse(MPMessageType.class, type).orElse(null);
        if (msgType == null) return;
        JsonNode args = actionArgs(node);
        switch (msgType) {
            case START_GAME -> handleStartGame(session, room, roomId, playerName);
            case ROLL -> handleOutcome(session, room, roomId, playerName, "ROLL", room.roll(playerName));
            case BUY -> handleOutcome(session, room, roomId, playerName, "BUY", room.buy(playerName));
            case PASS -> handleOutcome(session, room, roomId, playerName, "PASS", room.pass(playerName));
            case BUILD -> handleOutcome(session, room, roomId, playerName, "BUILD",
                room.build(playerName, integer(args, "tileIndex")));
            case USE_GET_OUT_CARD -> handleOutcome(session, room, roomId, playerName, "USE_GET_OUT_CARD",
                room.useGetOutCard(playerName));
            case PAY_JAIL_FINE -> handleOutcome(session, room, roomId, playerName, "PAY_JAIL_FINE",
                room.payJailFine(playerName));
            case END_TURN -> handleOutcome(session, room, roomId, playerName, "END_TURN", room.endTurn(playerName));
            default -> { /* 下行类型 */ }
        }
    }

    private JsonNode actionArgs(JsonNode node) {
        if (node == null) return null;
        JsonNode payload = node.path("payload");
        return payload.isObject() ? payload : node;
    }

    private Integer integer(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return null;
        try {
            return node.get(field).asInt();
        } catch (Exception e) {
            return null;
        }
    }

    private void handleStartGame(WebSocketSession session, MPRoom room, String roomId, String playerName) {
        MPRoom.StartResult result = room.startGame(playerName);
        if (result != MPRoom.StartResult.SUCCESS) {
            String message = switch (result) {
                case NOT_HOST -> "只有房主可以开局";
                case NOT_WAITING -> "对局已在进行中";
                case NOT_ENOUGH_PLAYERS -> "至少 2 名玩家入座才能开局";
                default -> "无法开局";
            };
            sendReject(session, roomId, "START_GAME", result.name(), message);
            return;
        }
        broadcast(roomId, GameMessage.of(GameMessageType.GAME_START, roomId, playerName,
            Map.of("room", room.toVO(null), "seatOrder", room.seatOrder())));
        broadcastState(roomId, room);
    }

    /** 统一处理动作结果：拒绝回发本人，成功则广播公共事件 + 中立状态 + 终局。 */
    private void handleOutcome(WebSocketSession session, MPRoom room, String roomId,
                               String playerName, String action, Outcome outcome) {
        if (!outcome.ok()) {
            sendReject(session, roomId, action, outcome.reason(), rejectMessage(outcome.reason()));
            return;
        }
        Event event = outcome.event();
        broadcastActionEvent(roomId, playerName, event);
        broadcastState(roomId, room);
        broadcastGameOverIfFinished(roomId, room, event);
    }

    public void broadcastState(String roomId, MPRoom room) {
        broadcast(roomId, GameMessage.of(MPMessageType.STATE_SYNC, roomId, "system", room.snapshot()));
    }

    /** 公共动作事件：action + 播报文案 lines + 骰点 + 当前玩家，全部公开。 */
    private void broadcastActionEvent(String roomId, String playerName, Event event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", event.action());
        payload.put("seatNo", event.seatNo());
        payload.put("playerName", playerName);
        payload.put("lines", event.lines());
        payload.put("diceTotal", event.diceTotal());
        broadcast(roomId, GameMessage.of(MPMessageType.ACTION_EVENT, roomId, playerName, payload));
    }

    private void broadcastGameOverIfFinished(String roomId, MPRoom room, Event event) {
        if (!event.gameOver() || room.getBoard() == null) return;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rankings", room.getBoard().rankings());
        payload.put("winnerSeatNo", room.getBoard().winnerSeatNo());
        broadcast(roomId, GameMessage.of(GameMessageType.GAME_OVER, roomId, "system", payload));
    }

    /** 座位变更中立广播（REST 入座/起身触发） */
    public void broadcastSeatChange(String roomId, String playerName, Integer seatNo) {
        MPRoom room = getRoom(roomId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("room", room == null ? null : room.toVO(null));
        payload.put("seatNo", seatNo);
        payload.put("playerName", playerName);
        broadcast(roomId, GameMessage.of(GameMessageType.SEAT_CHANGED, roomId, playerName, payload));
    }

    private void sendReject(WebSocketSession session, String roomId, String action, String reason, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", action);
        payload.put("reason", reason);
        payload.put("message", message);
        send(session, GameMessage.of(MPMessageType.ACTION_REJECT, roomId, "system", payload));
    }

    private String rejectMessage(String reason) {
        return switch (reason == null ? "" : reason) {
            case "NOT_PLAYING" -> "对局未开始或已结束";
            case "NOT_IN_GAME" -> "你还没有入座";
            case "NOT_YOUR_TURN" -> "还没轮到你";
            case "WRONG_PHASE" -> "当前阶段不能做这个操作";
            case "INVALID_DICE" -> "骰点无效";
            case "ALREADY_OWNED" -> "该地产已有主人";
            case "NOT_ENOUGH_CASH" -> "现金不足";
            case "NOT_BUILDABLE" -> "该格不能建房";
            case "NOT_OWNER" -> "这不是你的地产";
            case "COLOR_NOT_COMPLETE" -> "需集齐同色街区才能建房";
            case "MAX_HOUSES" -> "已达最高建筑等级";
            case "INVALID_TILE" -> "格子编号无效";
            case "RESOLVE_BUY_FIRST" -> "请先决定购买或放弃";
            case "NOT_IN_JAIL" -> "你不在监狱中";
            case "NO_GET_OUT_CARD" -> "没有免狱卡";
            default -> "操作被拒绝";
        };
    }
}
