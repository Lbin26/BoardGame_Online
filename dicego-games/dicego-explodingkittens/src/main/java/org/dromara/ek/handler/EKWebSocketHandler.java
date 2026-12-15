package org.dromara.ek.handler;

import lombok.extern.slf4j.Slf4j;
import org.dromara.ek.engine.EKBoard.Event;
import org.dromara.ek.engine.EKBoard.Outcome;
import org.dromara.ek.enums.EKMessageType;
import org.dromara.ek.manager.EKRoom;
import org.dromara.game.common.domain.vo.GameMessage;
import org.dromara.game.common.enums.GameMessageType;
import org.dromara.game.common.room.GameRoomManager;
import org.dromara.game.common.util.MessageTypeParser;
import org.dromara.game.common.ws.AbstractGameWebSocketHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 爆炸猫 WS 处理器。STATE_SYNC 按收件人个性化（本人手牌可见），
 * 预见/偷牌等私有信息只在 PRIVATE_INFO 下发给对应玩家，绝不进公共广播。
 */
@Slf4j
@Component
public class EKWebSocketHandler extends AbstractGameWebSocketHandler<EKRoom> {

    public EKWebSocketHandler(GameRoomManager<EKRoom> roomManager) {
        super(roomManager);
    }

    @Override
    protected Map<String, Object> selfSyncPayload(EKRoom room, String playerName) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("room", room.toVO(playerName));
        payload.put("snapshot", room.snapshot(playerName));
        return payload;
    }

    @Override
    protected Map<String, Object> joinBroadcastPayload(EKRoom room, String playerName) {
        return Map.of("room", room.toVO(null));
    }

    @Override
    protected String describeSeat(EKRoom room, String playerName) {
        Integer seat = room.seatOf(playerName);
        return seat == null ? "旁观" : "座位 " + seat;
    }

    @Override
    protected void handleGameMessage(WebSocketSession session, EKRoom room, String roomId,
                                     String playerName, String type, JsonNode node) {
        EKMessageType msgType = MessageTypeParser.parse(EKMessageType.class, type).orElse(null);
        if (msgType == null) return;
        JsonNode args = actionArgs(node);
        switch (msgType) {
            case START_GAME -> handleStartGame(session, room, roomId, playerName);
            case PLAY_ACTION -> handlePlayAction(session, room, roomId, playerName, text(args, "cardId"));
            case PLAY_COMBO -> handlePlayCombo(session, room, roomId, playerName, args);
            case END_TURN -> handleOutcome(session, room, roomId, playerName, "END_TURN", room.endTurn(playerName));
            case DEFUSE -> handleDefuse(session, room, roomId, playerName, args);
            default -> { /* 下行类型 */ }
        }
    }

    private JsonNode actionArgs(JsonNode node) {
        if (node == null) return null;
        JsonNode payload = node.path("payload");
        return payload.isObject() ? payload : node;
    }

    private String text(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return null;
        String value = node.get(field).asText();
        return value == null || value.isBlank() ? null : value;
    }

    private Integer integer(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return null;
        try {
            return node.get(field).asInt();
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> stringList(JsonNode node, String field) {
        List<String> list = new ArrayList<>();
        if (node == null || !node.has(field) || !node.get(field).isArray()) return list;
        for (JsonNode item : node.get(field)) list.add(item.asText());
        return list;
    }

    private void handleStartGame(WebSocketSession session, EKRoom room, String roomId, String playerName) {
        EKRoom.StartResult result = room.startGame(playerName);
        if (result != EKRoom.StartResult.SUCCESS) {
            String message = switch (result) {
                case NOT_HOST -> "只有房主可以开局";
                case NOT_WAITING -> "对局已在进行中";
                case NOT_ENOUGH_PLAYERS -> "至少 2 名玩家入座才能开局";
                default -> "无法开局";
            };
            sendReject(session, roomId, "START_GAME", result.name(), message);
            return;
        }
        broadcastPersonalized(roomId, name -> GameMessage.of(GameMessageType.GAME_START, roomId, playerName,
            Map.of("room", room.toVO(name), "seatOrder", room.seatOrder())));
        broadcastState(roomId, room);
    }

    private void handlePlayAction(WebSocketSession session, EKRoom room, String roomId,
                                  String playerName, String cardId) {
        if (cardId == null) {
            sendReject(session, roomId, "PLAY_ACTION", "CARD_NOT_IN_HAND", "请指定要出的牌");
            return;
        }
        handleOutcome(session, room, roomId, playerName, "PLAY_ACTION", room.playAction(playerName, cardId));
    }

    private void handlePlayCombo(WebSocketSession session, EKRoom room, String roomId,
                                 String playerName, JsonNode args) {
        List<String> cardIds = stringList(args, "cardIds");
        Integer targetSeatNo = integer(args, "targetSeatNo");
        handleOutcome(session, room, roomId, playerName, "PLAY_COMBO",
            room.playCombo(playerName, cardIds, targetSeatNo));
    }

    private void handleDefuse(WebSocketSession session, EKRoom room, String roomId,
                              String playerName, JsonNode args) {
        String cardId = text(args, "cardId");
        Integer position = integer(args, "position");
        handleOutcome(session, room, roomId, playerName, "DEFUSE", room.defuse(playerName, cardId, position));
    }

    /** 统一处理动作结果：拒绝回发本人，成功则广播公共事件+私有信息+个性化状态。 */
    private void handleOutcome(WebSocketSession session, EKRoom room, String roomId,
                               String playerName, String action, Outcome outcome) {
        if (!outcome.ok()) {
            sendReject(session, roomId, action, outcome.reason(), rejectMessage(outcome.reason()));
            return;
        }
        Event event = outcome.event();
        broadcastActionEvent(roomId, playerName, event);
        sendPrivateInfo(roomId, event.privateBySeat());
        broadcastState(roomId, room);
        broadcastGameOverIfFinished(roomId, room, event);
    }

    /** 全量状态：STATE_SYNC 必须个性化，不能群发同一快照！ */
    public void broadcastState(String roomId, EKRoom room) {
        broadcastPersonalized(roomId, name -> GameMessage.of(EKMessageType.STATE_SYNC, roomId,
            "system", room.snapshot(name)));
    }

    /** 公共动作事件：只含牌型/效果/张数/出局者，绝不携带手牌或私有牌。 */
    private void broadcastActionEvent(String roomId, String playerName, Event event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", event.action());
        payload.put("seatNo", event.seatNo());
        payload.put("playerName", playerName);
        payload.put("effect", event.effect());
        payload.put("card", event.card() == null ? null : Map.of(
            "cardId", event.card().cardId(),
            "type", event.card().type().name(),
            "catKind", event.card().catKind() == null ? "" : event.card().catKind()));
        payload.put("targetSeatNo", event.targetSeatNo());
        payload.put("drawnCards", event.drawnCards());
        payload.put("explodedSeatNo", event.explodedSeatNo());
        payload.put("defusedSeatNo", event.defusedSeatNo());
        payload.put("nextSeatNo", event.nextSeatNo());
        broadcast(roomId, GameMessage.of(EKMessageType.ACTION_EVENT, roomId, playerName, payload));
    }

    /** 私有信息（预见未来看牌/偷到的牌）：按玩家名定向推送，旁观者与其他玩家收不到。 */
    private void sendPrivateInfo(String roomId, Map<String, Map<String, Object>> privateBySeat) {
        if (privateBySeat == null || privateBySeat.isEmpty()) return;
        // 对所有连接都发一条 PRIVATE_INFO：有信息的带内容，其余带空对象（前端忽略），
        // 避免 broadcastPersonalized 返回 null 时下发 "null" 字面量。
        broadcastPersonalized(roomId, name -> GameMessage.of(EKMessageType.PRIVATE_INFO, roomId, "system",
            privateBySeat.getOrDefault(name, Map.of())));
    }

    private void broadcastGameOverIfFinished(String roomId, EKRoom room, Event event) {
        if (!event.gameOver()) return;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rankings", event.rankings());
        payload.put("winnerSeatNo", event.winnerSeatNo());
        broadcast(roomId, GameMessage.of(GameMessageType.GAME_OVER, roomId, "system", payload));
    }

    /** 座位变更中立广播（REST 入座/起身触发） */
    public void broadcastSeatChange(String roomId, String playerName, Integer seatNo) {
        EKRoom room = getRoom(roomId);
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
        send(session, GameMessage.of(EKMessageType.ACTION_REJECT, roomId, "system", payload));
    }

    private String rejectMessage(String reason) {
        return switch (reason == null ? "" : reason) {
            case "NOT_PLAYING" -> "对局未开始或已结束";
            case "NOT_IN_GAME" -> "你还没有入座";
            case "NOT_YOUR_TURN" -> "还没轮到你";
            case "WRONG_PHASE" -> "当前阶段不能做这个操作";
            case "CARD_NOT_IN_HAND" -> "这张牌不在你的手牌中";
            case "CARD_NOT_ACTION" -> "这张牌不能主动打出";
            case "INVALID_TARGET" -> "目标玩家无效";
            case "INVALID_COMBO" -> "这几张牌不能组成有效组合";
            case "TARGET_NO_CARDS" -> "目标玩家没有牌可拿";
            case "NO_TARGET" -> "没有可偷牌的玩家";
            case "NOT_DEFUSE_OWNER" -> "现在不是你拆弹";
            case "CARD_NOT_DEFUSE" -> "请打出一张拆弹猫";
            case "INVALID_POSITION" -> "插回位置无效";
            default -> "操作被拒绝";
        };
    }
}
