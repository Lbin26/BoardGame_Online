package org.dromara.root.handler;

import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.domain.vo.GameMessage;
import org.dromara.game.common.enums.GameMessageType;
import org.dromara.game.common.enums.RoomStatus;
import org.dromara.game.common.room.GameRoomManager;
import org.dromara.game.common.util.MessageTypeParser;
import org.dromara.game.common.ws.AbstractGameWebSocketHandler;
import org.dromara.root.engine.RootEngine;
import org.dromara.root.enums.RootAction;
import org.dromara.root.enums.RootMessageType;
import org.dromara.root.manager.RootRoom;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 茂林源记 WS 处理器：连接/聊天/心跳/AFK/解散/关房全走公用基类，
 * 本类只处理 START_GAME / ACTION / END_TURN / CONFIRM_PHASE 四条游戏消息与快照广播。
 */
@Slf4j
@Component
public class RootWebSocketHandler extends AbstractGameWebSocketHandler<RootRoom> {

    /** roomId → 上次已广播终局的 eventSeq，避免重复播 GAME_OVER */
    private final ConcurrentHashMap<String, Long> announcedGameOver = new ConcurrentHashMap<>();

    public RootWebSocketHandler(GameRoomManager<RootRoom> roomManager) {
        super(roomManager);
    }

    @Override
    protected Map<String, Object> selfSyncPayload(RootRoom room, String playerName) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("room", room.toVO(playerName));
        payload.put("snapshot", room.snapshot(playerName));
        return payload;
    }

    @Override
    protected Map<String, Object> joinBroadcastPayload(RootRoom room, String playerName) {
        // 中立房间信息，不携带快照，避免覆盖他人视角
        return Map.of("room", room.toVO(null));
    }

    @Override
    protected String describeSeat(RootRoom room, String playerName) {
        Integer seat = room.seatOf(playerName);
        return seat == null ? "旁观" : "座位 " + seat;
    }

    @Override
    protected void handleGameMessage(WebSocketSession session, RootRoom room, String roomId,
                                     String playerName, String type, JsonNode node) {
        RootMessageType messageType = MessageTypeParser.parse(RootMessageType.class, type).orElse(null);
        if (messageType == null) return;
        switch (messageType) {
            case START_GAME -> handleStartGame(session, room, roomId, playerName);
            case SETUP_CHOICE -> handleSetupChoice(session, room, roomId, playerName, node);
            case ACTION -> handleAction(session, room, roomId, playerName, node);
            case END_TURN -> handleEndTurn(session, room, roomId, playerName);
            case CONFIRM_PHASE -> handleConfirmPhase(session, room, roomId, playerName);
            default -> { /* 下行类型 */ }
        }
    }

    private void handleStartGame(WebSocketSession session, RootRoom room, String roomId, String playerName) {
        RootRoom.StartResult result = room.startGame(playerName);
        if (result != RootRoom.StartResult.SUCCESS) {
            String message = switch (result) {
                case NOT_HOST -> "只有房主可以开始对局";
                case NOT_WAITING -> "对局已在进行中";
                case NOT_ENOUGH_PLAYERS -> "至少 2 名玩家入座才能开始";
                default -> "无法开始";
            };
            sendReject(session, roomId, "START_GAME", result.name(), message);
            return;
        }
        broadcastPersonalized(roomId, name -> GameMessage.of(GameMessageType.GAME_START, roomId, playerName,
            Map.of("room", room.toVO(name), "snapshot", room.snapshot(name))));
        broadcastState(roomId, room);
    }

    private void handleSetupChoice(WebSocketSession session, RootRoom room, String roomId,
                                   String playerName, JsonNode node) {
        JsonNode payload = node.path("payload");
        RootEngine.SetupChoice choice = new RootEngine.SetupChoice(
            textOrNull(payload, "clearingId"),
            textOrNull(payload, "buildingType"),
            textOrNull(payload, "leaderKey"),
            textOrNull(payload, "vagabondKey"),
            List.of());
        RootEngine.SetupResult result = room.setupChoice(playerName, choice);
        if (result != RootEngine.SetupResult.SUCCESS) {
            sendReject(session, roomId, "SETUP_CHOICE", result.name(), setupRejectMessage(result));
            return;
        }
        // 布置阶段每次选择都会改变可见信息，直接全量推送
        broadcastState(roomId, room);
    }

    private static String setupRejectMessage(RootEngine.SetupResult result) {
        return switch (result) {
            case NOT_SETUP -> "当前不是布置阶段";
            case NOT_ACTOR -> "还没轮到你布置";
            case INVALID_STAGE -> "当前步骤无需选择";
            case INVALID_CHOICE -> "布置选项无效";
            case NOT_CORNER -> "请选择地图角落的清空地";
            case NOT_ADJACENT -> "请选择与城堡相邻的清空地";
            case SLOT_TAKEN -> "该清空地建筑槽已满";
            case DUPLICATE -> "该清空地已经布置过建筑";
            default -> "无法完成布置";
        };
    }

    private void handleAction(WebSocketSession session, RootRoom room, String roomId,
                              String playerName, JsonNode node) {
        String rawAction = node.path("payload").path("action").asText();
        RootAction action = RootAction.of(rawAction);
        if (action == null) {
            sendReject(session, roomId, "ACTION", "INVALID_ACTION", "无效行动");
            return;
        }
        JsonNode payload = node.path("payload");
        JsonNode targetNode = payload.path("targetSeatNo");
        Integer targetSeatNo = targetNode.isMissingNode() || targetNode.isNull() ? null : targetNode.asInt();
        // MOVE 可传 pieces: { WARRIOR: 2, TOKEN: 1, "BUILDING:WORKSHOP": 1 }
        Map<String, Integer> pieces = new LinkedHashMap<>();
        JsonNode piecesNode = payload.path("pieces");
        if (piecesNode.isObject()) {
            for (Map.Entry<String, JsonNode> e : piecesNode.properties()) {
                pieces.put(e.getKey(), e.getValue().asInt(0));
            }
        }
        RootEngine.ActionParams params = new RootEngine.ActionParams(
            targetSeatNo,
            textOrNull(payload, "clearingId"),
            textOrNull(payload, "targetClearingId"),
            textOrNull(payload, "cardKey"),
            payload.path("count").asInt(0),
            pieces);

        long before = room.eventSeq();
        RootEngine.ActionResult result = room.act(playerName, action, params);
        if (result != RootEngine.ActionResult.SUCCESS) {
            sendReject(session, roomId, "ACTION", result.name(), actionRejectMessage(result));
            return;
        }
        broadcastStateIfChanged(roomId, room, before);
        broadcastGameOverIfFinished(roomId, room);
    }

    private void handleEndTurn(WebSocketSession session, RootRoom room, String roomId, String playerName) {
        long before = room.eventSeq();
        if (!room.endTurn(playerName)) {
            sendReject(session, roomId, "END_TURN", "NOT_ALLOWED", "当前不是你的回合");
            return;
        }
        broadcastStateIfChanged(roomId, room, before);
    }

    private void handleConfirmPhase(WebSocketSession session, RootRoom room, String roomId, String playerName) {
        long before = room.eventSeq();
        RootEngine.ConfirmResult result = room.confirmStep(playerName);
        if (result != RootEngine.ConfirmResult.SUCCESS) {
            String message = switch (result) {
                case NOT_ALLOWED -> "当前时段无需确认";
                case NOT_PLAYER -> "你不在本局座位中";
                case ALREADY_CONFIRMED -> "你已经确认过了";
                default -> "确认失败";
            };
            sendReject(session, roomId, "CONFIRM_PHASE", result.name(), message);
            return;
        }
        broadcastStateIfChanged(roomId, room, before);
        broadcastGameOverIfFinished(roomId, room);
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode n = node.path(field);
        return n.isMissingNode() || n.isNull() ? null : n.asText();
    }

    private static String actionRejectMessage(RootEngine.ActionResult result) {
        return switch (result) {
            case NOT_YOUR_TURN -> "当前不是你的回合";
            case NO_ACTIONS_LEFT -> "行动点已用尽，请结束回合";
            case INVALID_ACTION -> "该派系不能执行此行动";
            case PHASE_NOT_DAY -> "黎明/夜晚需先全员确认才能行动";
            case INVALID_TARGET -> "目标清空地无效或不相邻";
            case NOT_CONTROLLED -> "需要在己方统治的清空地执行";
            case NO_SLOTS -> "该清空地建筑槽已满";
            case NO_RESOURCE -> "资源不足（木材/士兵/制作件）";
            case NO_CARD -> "手牌中没有可用卡牌";
            case NO_SUPPORTER -> "民意牌不足，无法进入敌方重兵把守的清空地";
            case GAME_OVER -> "对局已结束";
            case NOT_PLAYING -> "对局尚未开始";
            default -> "无法执行行动";
        };
    }

    // ---- 下行广播 ----

    public void broadcastState(String roomId, RootRoom room) {
        broadcastPersonalized(roomId, name -> GameMessage.of(RootMessageType.STATE_SYNC, roomId, "system",
            room.snapshot(name)));
    }

    public void broadcastStateIfChanged(String roomId, RootRoom room, long beforeSeq) {
        if (room.eventSeq() > beforeSeq) broadcastState(roomId, room);
    }

    public void broadcastGameOverIfFinished(String roomId, RootRoom room) {
        if (room.getStatus() != RoomStatus.FINISHED) return;
        long seq = room.eventSeq();
        Long previous = announcedGameOver.get(roomId);
        if (previous != null && previous >= seq) return;
        announcedGameOver.put(roomId, seq);
        RootEngine engine = room.getEngine();
        broadcast(roomId, GameMessage.of(GameMessageType.GAME_OVER, roomId, "system",
            Map.of("rankings", engine == null ? List.of() : engine.rankings())));
    }

    /** REST 入座/起身触发的中立广播 */
    public void broadcastSeatChange(String roomId, String playerName, Integer seatNo) {
        RootRoom room = getRoom(roomId);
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
        send(session, GameMessage.of(RootMessageType.ACTION_REJECT, roomId, "system", payload));
    }
}
