package org.dromara.uno.handler;

import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.domain.vo.GameMessage;
import org.dromara.game.common.enums.GameMessageType;
import org.dromara.game.common.room.GameRoomManager;
import org.dromara.game.common.util.MessageTypeParser;
import org.dromara.game.common.ws.AbstractGameWebSocketHandler;
import org.dromara.uno.domain.UnoCard;
import org.dromara.uno.engine.UnoBoard.Event;
import org.dromara.uno.engine.UnoBoard.Outcome;
import org.dromara.uno.enums.UnoMessageType;
import org.dromara.uno.manager.UnoRoom;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * UNO WS 处理器。所有状态广播按收件人调用 {@code room.snapshot(name)}，
 * 通过 broadcastPersonalized 下发，避免他人手牌（隐藏信息）泄露。
 */
@Slf4j
@Component
public class UnoWebSocketHandler extends AbstractGameWebSocketHandler<UnoRoom> {

    public UnoWebSocketHandler(GameRoomManager<UnoRoom> roomManager) {
        super(roomManager);
    }

    @Override
    protected Map<String, Object> selfSyncPayload(UnoRoom room, String playerName) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("room", room.toVO(playerName));
        payload.put("snapshot", room.snapshot(playerName));
        return payload;
    }

    @Override
    protected Map<String, Object> joinBroadcastPayload(UnoRoom room, String playerName) {
        return Map.of("room", room.toVO(null));
    }

    @Override
    protected String describeSeat(UnoRoom room, String playerName) {
        Integer seat = room.seatOf(playerName);
        return seat == null ? "旁观" : "座位 " + seat;
    }

    @Override
    protected void handleGameMessage(WebSocketSession session, UnoRoom room, String roomId,
                                     String playerName, String type, JsonNode node) {
        UnoMessageType msgType = MessageTypeParser.parse(UnoMessageType.class, type).orElse(null);
        if (msgType == null) return;
        JsonNode args = actionArgs(node);
        switch (msgType) {
            case START_GAME -> handleStartGame(session, room, roomId, playerName);
            case PLAY_CARD -> handlePlayCard(session, room, roomId, playerName, args);
            case DRAW -> handleDraw(session, room, roomId, playerName);
            case CALL_UNO -> handleCallUno(session, room, roomId, playerName);
            case CATCH_UNO -> handleCatchUno(session, room, roomId, playerName);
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

    private void handleStartGame(WebSocketSession session, UnoRoom room, String roomId, String playerName) {
        UnoRoom.StartResult result = room.startGame(playerName);
        if (result != UnoRoom.StartResult.SUCCESS) {
            String message = switch (result) {
                case NOT_HOST -> "只有房主可以开局";
                case NOT_WAITING -> "对局已在进行中";
                case NOT_ENOUGH_PLAYERS -> "至少 2 名玩家入座才能开局";
                default -> "无法开局";
            };
            sendReject(session, roomId, "START_GAME", result.name(), message);
            return;
        }
        // GAME_START 按收件人带 mySeatNo；同时每人只拿到自己的视角
        broadcastPersonalized(roomId, name -> GameMessage.of(GameMessageType.GAME_START, roomId, playerName,
            Map.of("room", room.toVO(name), "seatOrder", room.seatOrder())));
        broadcastState(roomId, room);
    }

    private void handlePlayCard(WebSocketSession session, UnoRoom room, String roomId,
                                String playerName, JsonNode args) {
        String cardId = text(args, "cardId");
        String chosenColor = text(args, "chosenColor");
        boolean calledUno = args != null && args.has("calledUno") && !args.get("calledUno").isNull()
            && args.get("calledUno").asBoolean(false);
        if (cardId == null) {
            sendReject(session, roomId, "PLAY_CARD", "CARD_NOT_IN_HAND", "请指定要出的牌");
            return;
        }
        Outcome outcome = room.playCard(playerName, cardId, chosenColor, calledUno);
        if (!outcome.ok()) {
            sendReject(session, roomId, "PLAY_CARD", outcome.reason(), playRejectMessage(outcome.reason()));
            return;
        }
        broadcastCardPlayed(roomId, room, playerName, cardId, chosenColor, calledUno, outcome.event());
    }

    private void handleDraw(WebSocketSession session, UnoRoom room, String roomId, String playerName) {
        Outcome outcome = room.draw(playerName);
        if (!outcome.ok()) {
            sendReject(session, roomId, "DRAW", outcome.reason(), drawRejectMessage(outcome.reason()));
            return;
        }
        broadcastCardDrawn(roomId, room, playerName, outcome.event());
    }

    private void handleCallUno(WebSocketSession session, UnoRoom room, String roomId, String playerName) {
        Outcome outcome = room.callUno(playerName);
        if (!outcome.ok()) {
            sendReject(session, roomId, "CALL_UNO", outcome.reason(), callUnoRejectMessage(outcome.reason()));
            return;
        }
        broadcastUnoCalled(roomId, room, playerName);
    }

    private void handleCatchUno(WebSocketSession session, UnoRoom room, String roomId, String playerName) {
        Outcome outcome = room.catchUno(playerName);
        if (!outcome.ok()) {
            sendReject(session, roomId, "CATCH_UNO", outcome.reason(), catchUnoRejectMessage(outcome.reason()));
            return;
        }
        broadcastUnoCaught(roomId, room, playerName, outcome.event());
    }

    // ---- 下行广播 ----

    /** 全量状态：STATE_SYNC 必须个性化，不能群发同一快照！ */
    public void broadcastState(String roomId, UnoRoom room) {
        broadcastPersonalized(roomId, name -> GameMessage.of(UnoMessageType.STATE_SYNC, roomId,
            "system", room.snapshot(name)));
    }

    /** 出牌结果（牌与效果公开）+ 染色/UNO/惩罚事件 + 个性化状态 */
    public void broadcastCardPlayed(String roomId, UnoRoom room, String playerName, String cardId,
                                    String chosenColor, boolean calledUno, Event event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("seatNo", event.seatNo());
        payload.put("playerName", playerName);
        payload.put("card", cardView(event.card()));
        payload.put("effect", event.effect());
        payload.put("chosenColor", event.chosenColor() == null ? null : event.chosenColor().name());
        payload.put("drawnCards", event.drawnCards());
        payload.put("penaltyCards", event.penaltyCards());
        payload.put("nextSeatNo", event.nextSeatNo());
        broadcast(roomId, GameMessage.of(UnoMessageType.CARD_PLAYED, roomId, playerName, payload));

        if (event.chosenColor() != null) {
            broadcast(roomId, GameMessage.of(UnoMessageType.COLOR_CHOSEN, roomId, playerName,
                Map.of("seatNo", event.seatNo(), "color", event.chosenColor().name(), "cardId", cardId)));
        }
        if (event.unoCalled()) {
            broadcastUnoCalled(roomId, room, playerName);
        }
        if (event.unoWindowOpened()) {
            broadcast(roomId, GameMessage.of(UnoMessageType.UNO_WINDOW, roomId, playerName,
                Map.of("seatNo", event.seatNo(), "playerName", playerName,
                    "deadlineMs", event.unoWindowDeadlineMs())));
        }
        if (event.penaltyCards() > 0) {
            Map<String, Object> penalty = new LinkedHashMap<>();
            penalty.put("seatNo", event.seatNo());
            penalty.put("playerName", playerName);
            penalty.put("cards", event.penaltyCards());
            penalty.put("reason", "UNO_NOT_CALLED");
            broadcast(roomId, GameMessage.of(UnoMessageType.UNO_PENALTY, roomId, "system", penalty));
        }
        broadcastState(roomId, room);
        broadcastGameOverIfFinished(roomId, room, event);
    }

    /** 抽牌结果：只公开张数，绝不携带抽到的具体牌。 */
    public void broadcastCardDrawn(String roomId, UnoRoom room, String playerName, Event event) {
        broadcast(roomId, GameMessage.of(UnoMessageType.CARD_DRAWN, roomId, playerName,
            Map.of("seatNo", event.seatNo(), "playerName", playerName,
                "count", event.drawnCards(), "nextSeatNo", event.nextSeatNo())));
        broadcastState(roomId, room);
    }

    public void broadcastUnoCalled(String roomId, UnoRoom room, String playerName) {
        Integer seat = room.seatOf(playerName);
        broadcast(roomId, GameMessage.of(UnoMessageType.UNO_CALLED, roomId, playerName,
            Map.of("seatNo", seat == null ? -1 : seat, "playerName", playerName, "remaining", 1)));
        broadcastState(roomId, room);
    }

    /** 抓喊成功：公开抓喊者与被罚者，不携带任何手牌。 */
    public void broadcastUnoCaught(String roomId, UnoRoom room, String catcherName, Event event) {
        Integer targetSeat = event.penaltySeatNo();
        String targetName = targetSeat == null || room.getBoard() == null || room.getBoard().playerOf(targetSeat) == null
            ? "玩家" : room.getBoard().playerOf(targetSeat).getName();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("catcherSeatNo", event.seatNo());
        payload.put("catcherName", catcherName);
        payload.put("targetSeatNo", targetSeat);
        payload.put("targetName", targetName);
        payload.put("cards", event.penaltyCards());
        broadcast(roomId, GameMessage.of(UnoMessageType.UNO_CAUGHT, roomId, "system", payload));
        broadcastState(roomId, room);
    }

    /** 终局公共广播（GAME_OVER 为公共消息类型）+ 个性化状态 */
    private void broadcastGameOverIfFinished(String roomId, UnoRoom room, Event event) {
        if (!event.gameOver()) return;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rankings", event.rankings());
        payload.put("winnerSeatNo", event.winnerSeatNo());
        payload.put("winnerScore", room.getBoard() == null ? 0 : room.getBoard().winnerScore());
        broadcast(roomId, GameMessage.of(GameMessageType.GAME_OVER, roomId, "system", payload));
    }

    /** 座位变更中立广播（REST 入座/起身触发） */
    public void broadcastSeatChange(String roomId, String playerName, Integer seatNo) {
        UnoRoom room = getRoom(roomId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("room", room == null ? null : room.toVO(null));
        payload.put("seatNo", seatNo);
        payload.put("playerName", playerName);
        broadcast(roomId, GameMessage.of(GameMessageType.SEAT_CHANGED, roomId, playerName, payload));
    }

    private Map<String, Object> cardView(UnoCard card) {
        if (card == null) return Map.of();
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("cardId", card.cardId());
        view.put("color", card.color().name());
        view.put("type", card.type().name());
        view.put("number", card.number());
        return view;
    }

    private void sendReject(WebSocketSession session, String roomId, String action, String reason, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", action);
        payload.put("reason", reason);
        payload.put("message", message);
        send(session, GameMessage.of(UnoMessageType.ACTION_REJECT, roomId, "system", payload));
    }

    private String playRejectMessage(String reason) {
        return switch (reason == null ? "" : reason) {
            case "NOT_PLAYING" -> "对局未开始或已结束";
            case "NOT_IN_GAME" -> "你还没有入座";
            case "NOT_YOUR_TURN" -> "还没轮到你出牌";
            case "CARD_NOT_IN_HAND" -> "这张牌不在你的手牌中";
            case "CARD_MISMATCH" -> "这张牌不能跟当前的牌";
            case "COLOR_REQUIRED" -> "万能牌必须指定颜色";
            default -> "无法出牌";
        };
    }

    private String drawRejectMessage(String reason) {
        return switch (reason == null ? "" : reason) {
            case "NOT_PLAYING" -> "对局未开始或已结束";
            case "NOT_IN_GAME" -> "你还没有入座";
            case "NOT_YOUR_TURN" -> "还没轮到你抽牌";
            case "HAS_PLAYABLE_CARD" -> "你还有可以出的牌，不能摸牌";
            case "DECK_EMPTY" -> "牌堆已空，无法抽牌";
            default -> "无法抽牌";
        };
    }

    private String callUnoRejectMessage(String reason) {
        return switch (reason == null ? "" : reason) {
            case "NOT_PLAYING" -> "对局未开始或已结束";
            case "NOT_IN_GAME" -> "你还没有入座";
            case "NO_UNO_WINDOW" -> "当前没有抓喊窗口";
            case "NOT_UNO_OWNER" -> "只有剩一张牌的玩家可以喊 UNO";
            case "UNO_WINDOW_EXPIRED" -> "喊 UNO 的 2 秒窗口已结束";
            case "NOT_ONE_CARD_LEFT" -> "只剩一张牌时才能喊 UNO";
            default -> "无法喊 UNO";
        };
    }

    private String catchUnoRejectMessage(String reason) {
        return switch (reason == null ? "" : reason) {
            case "NOT_PLAYING" -> "对局未开始或已结束";
            case "NOT_IN_GAME" -> "你还没有入座";
            case "NO_UNO_WINDOW" -> "当前没有可抓的 UNO";
            case "CANNOT_CATCH_SELF" -> "不能抓自己";
            case "UNO_WINDOW_OPEN" -> "2 秒窗口还没结束，暂时不能抓";
            default -> "无法抓喊";
        };
    }
}
