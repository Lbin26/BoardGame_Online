package org.dromara.throne.handler;

import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.domain.vo.GameMessage;
import org.dromara.game.common.enums.GameMessageType;
import org.dromara.game.common.room.GameRoomManager;
import org.dromara.game.common.util.MessageTypeParser;
import org.dromara.game.common.ws.AbstractGameWebSocketHandler;
import org.dromara.throne.domain.AutoAction;
import org.dromara.throne.domain.DiceRollState;
import org.dromara.throne.domain.SkillOptions;
import org.dromara.throne.engine.CardUseResult;
import org.dromara.throne.engine.SkillResolution;
import org.dromara.throne.enums.ThroneMessageType;
import org.dromara.throne.manager.ThroneMatchRoom;
import org.dromara.throne.manager.ThroneRoom;
import org.dromara.throne.manager.Winner;
import org.dromara.throne.service.ThroneMatchRecorder;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 王权投铸协议层。只负责消息解析、权限校验与广播，规则判断全部委托 ThroneRoom。
 * 手牌属于私有信息：STATE_SYNC / GAME_START 一律走 broadcastPersonalized。
 */
@Slf4j
@Component
public class ThroneWebSocketHandler extends AbstractGameWebSocketHandler<ThroneMatchRoom> {

    private final ThroneMatchRecorder matchRecorder;

    public ThroneWebSocketHandler(GameRoomManager<ThroneMatchRoom> roomManager,
                                  ThroneMatchRecorder matchRecorder) {
        super(roomManager);
        this.matchRecorder = matchRecorder;
    }

    @Override
    protected Map<String, Object> selfSyncPayload(ThroneMatchRoom room, String playerName) {
        return Map.of("room", room.toVO(playerName), "snapshot", room.snapshot(playerName));
    }

    @Override
    protected Map<String, Object> joinBroadcastPayload(ThroneMatchRoom room, String playerName) {
        return Map.of("room", room.toVO(null));
    }

    @Override
    protected String describeSeat(ThroneMatchRoom room, String playerName) {
        Integer seat = room.seatOf(playerName);
        return seat == null ? "旁观" : seat + " 号位";
    }

    @Override
    protected void handleGameMessage(
        WebSocketSession session,
        ThroneMatchRoom room,
        String roomId,
        String playerName,
        String type,
        JsonNode node
    ) {
        Optional<ThroneMessageType> parsed = MessageTypeParser.parse(ThroneMessageType.class, type);
        if (parsed.isEmpty()) {
            sendReject(session, roomId, type, "UNKNOWN_TYPE", "未知消息类型");
            return;
        }
        JsonNode payload = node.path("payload");
        ThroneRoom engine = room.engine();
        try {
            switch (parsed.get()) {
                case SELECT_HERO -> selectHero(roomId, room, playerName, payload);
                case START_GAME -> startGame(session, roomId, room, playerName);
                case ROLL_DICE -> rollDice(roomId, room, playerName, payload, engine);
                case PREVIEW_SKILL -> previewSkill(session, roomId, room, playerName, payload, engine);
                case DECLARE_SKILL -> declareSkill(session, roomId, room, playerName, payload, engine);
                case PLAY_CARD -> playCard(session, roomId, room, playerName, payload, engine);
                case DISCARD_CARD -> discardCard(session, roomId, room, playerName, payload, engine);
                case ADVANCE_PHASE -> advancePhase(roomId, room, playerName, engine);
                default -> sendReject(session, roomId, type, "UNKNOWN_TYPE", "该消息不支持上行");
            }
        } catch (RuntimeException e) {
            log.warn("王权投铸消息处理失败: room={} player={} type={} err={}",
                roomId, playerName, type, e.getMessage());
            sendReject(session, roomId, type, "ACTION_REJECTED", e.getMessage());
        }
    }

    private void selectHero(String roomId, ThroneMatchRoom room, String playerName, JsonNode payload) {
        requireSeated(room, playerName);
        String heroId = text(payload, "heroId");
        if (!room.selectHero(playerName, heroId)) {
            throw new IllegalArgumentException("英雄无效或对局已开始");
        }
        broadcast(roomId, GameMessage.of(GameMessageType.SEAT_CHANGED, roomId, playerName,
            Map.of("room", room.toVO(null))));
    }

    private void startGame(WebSocketSession session, String roomId, ThroneMatchRoom room, String playerName) {
        requireSeated(room, playerName);
        if (!isHost(room, playerName)) {
            throw new IllegalArgumentException("只有房主可以开始游戏");
        }
        if (!room.startGame()) {
            throw new IllegalArgumentException("至少需要两名玩家都选好英雄");
        }
        broadcastPersonalized(roomId, name ->
            GameMessage.of(ThroneMessageType.GAME_START, roomId, name, room.snapshot(name)));
        broadcastState(roomId, room);
    }

    private void rollDice(String roomId, ThroneMatchRoom room, String playerName,
                          JsonNode payload, ThroneRoom engine) {
        requireSeated(room, playerName);
        DiceRollState dice = engine.rollDice(playerName, parseKept(payload.path("kept")));
        broadcast(roomId, GameMessage.of(ThroneMessageType.DICE_RESULT, roomId, playerName, dice));
        broadcastState(roomId, room);
    }

    /** 技能预估只回给请求者，不广播，避免泄露个人骰面/指示物视角。 */
    private void previewSkill(WebSocketSession session, String roomId, ThroneMatchRoom room,
                              String playerName, JsonNode payload, ThroneRoom engine) {
        requireSeated(room, playerName);
        var preview = engine.previewSkill(playerName,
            text(payload, "skillId"), text(payload, "targetId"), parseSkillOptions(payload));
        if (preview == null) {
            sendReject(session, roomId, "PREVIEW_SKILL", "SKILL_REJECTED", "当前无法预览该技能");
            return;
        }
        send(session, GameMessage.of(ThroneMessageType.SKILL_PREVIEW, roomId, playerName, preview));
    }

    private void declareSkill(WebSocketSession session, String roomId, ThroneMatchRoom room,
                              String playerName, JsonNode payload, ThroneRoom engine) {
        requireSeated(room, playerName);
        SkillResolution resolution = engine.resolveSkill(playerName,
            text(payload, "skillId"), text(payload, "targetId"), parseSkillOptions(payload));
        if (resolution.failed()) {
            sendReject(session, roomId, "DECLARE_SKILL", "SKILL_REJECTED", resolution.error());
            return;
        }
        if (resolution.skipped()) {
            broadcast(roomId, GameMessage.of(ThroneMessageType.PHASE_CHANGED, roomId, playerName,
                Map.of("phase", engine.phase().name(), "roundOver", false)));
            broadcastState(roomId, room);
            return;
        }
        broadcast(roomId, GameMessage.of(ThroneMessageType.SKILL_RESULT, roomId, playerName, resolution.result()));
        broadcastState(roomId, room);
        checkGameOver(roomId, room);
    }

    private void playCard(WebSocketSession session, String roomId, ThroneMatchRoom room,
                          String playerName, JsonNode payload, ThroneRoom engine) {
        requireSeated(room, playerName);
        CardUseResult result = engine.playCard(playerName, text(payload, "cardId"), text(payload, "targetId"));
        if (!result.success()) {
            sendReject(session, roomId, "PLAY_CARD", "CARD_REJECTED", result.message());
            return;
        }
        broadcast(roomId, GameMessage.of(ThroneMessageType.CARD_RESULT, roomId, playerName,
            Map.of("message", result.message(), "effects", result.effects())));
        broadcastState(roomId, room);
        checkGameOver(roomId, room);
    }

    private void discardCard(WebSocketSession session, String roomId, ThroneMatchRoom room,
                             String playerName, JsonNode payload, ThroneRoom engine) {
        requireSeated(room, playerName);
        CardUseResult result = engine.discardCard(playerName, text(payload, "cardId"));
        if (!result.success()) {
            sendReject(session, roomId, "DISCARD_CARD", "CARD_REJECTED", result.message());
            return;
        }
        broadcast(roomId, GameMessage.of(ThroneMessageType.CARD_RESULT, roomId, playerName,
            Map.of("message", result.message(), "effects", List.of())));
        broadcastState(roomId, room);
    }

    private void advancePhase(String roomId, ThroneMatchRoom room, String playerName, ThroneRoom engine) {
        requireSeated(room, playerName);
        var change = engine.advancePhase();
        broadcast(roomId, GameMessage.of(ThroneMessageType.PHASE_CHANGED, roomId, playerName,
            Map.of("phase", change.phase() == null ? "" : change.phase().name(),
                "roundOver", change.roundOver(),
                "nextPlayerId", change.nextPlayerId() == null ? "" : change.nextPlayerId())));
        broadcastState(roomId, room);
        // 切换玩家时执行 UPKEEP，灼烧可能致死——这里也要收敛到终局结算
        checkGameOver(roomId, room);
    }

    /** 供 REST 入座使用：座位变化广播给全房，载荷中立。 */
    public void broadcastSeatChange(String roomId, ThroneMatchRoom room, String playerName) {
        broadcast(roomId, GameMessage.of(GameMessageType.SEAT_CHANGED, roomId, playerName,
            Map.of("room", room.toVO(null))));
    }

    private void broadcastState(String roomId, ThroneMatchRoom room) {
        broadcastPersonalized(roomId, name ->
            GameMessage.of(ThroneMessageType.STATE_SYNC, roomId, name, room.snapshot(name)));
    }

    /** 超时任务代执行一步后广播提示，并顺带做终局判定。 */
    public void broadcastAutoAction(String roomId, ThroneMatchRoom room, AutoAction action) {
        broadcast(roomId, GameMessage.of(ThroneMessageType.AUTO_ACTION, roomId, "system", action));
        broadcastState(roomId, room);
        checkGameOver(roomId, room);
    }

    /**
     * 终局唯一出口：CAS 保证 GAME_OVER 只广播一次、战绩只落一次。
     * DB 异常被吞掉，可玩性优先（与胡闹运动会同口径）。
     */
    public void checkGameOver(String roomId, ThroneMatchRoom room) {
        List<String> winnerIds = room.engine().winnerIds();
        if (winnerIds.isEmpty() || !room.markSettledOnce()) {
            return;
        }
        room.markFinishedIfOver();
        Winner winner = room.engine().winner();
        List<String> winnerNames = winner.winnerNames();
        // 单值字段保留给旧前端，多值字段用于 3-4 人并列获胜。
        broadcast(roomId, GameMessage.of(ThroneMessageType.GAME_OVER, roomId, "system",
            Map.of(
                "winnerId", winnerIds.get(0),
                "winnerName", winnerNames.get(0),
                "winnerIds", winnerIds,
                "winnerNames", winnerNames)));
        try {
            matchRecorder.onFinish(room, winner);
        } catch (Exception e) {
            log.error("房间 {} 战绩落库失败: {}", roomId, e.getMessage(), e);
        }
    }

    private void requireSeated(ThroneMatchRoom room, String playerName) {
        if (room.seatOf(playerName) == null) {
            throw new IllegalArgumentException("请先入座再操作");
        }
    }

    private void sendReject(WebSocketSession session, String roomId, String action,
                            String reason, String message) {
        send(session, GameMessage.of(ThroneMessageType.ACTION_REJECT, roomId, "system",
            Map.of("action", action, "reason", reason, "message", message == null ? "操作被拒绝" : message)));
    }

    /** kept 为 null → 首次投掷；支持布尔数组或下标数组两种口径。 */
    private List<Boolean> parseKept(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull() || !node.isArray()) {
            return null;
        }
        List<Boolean> kept = new ArrayList<>();
        for (JsonNode item : node) {
            kept.add(item.isBoolean() ? item.asBoolean() : item.asInt() >= 0);
        }
        return kept;
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }

    /** 旧客户端不传 options 时默认全开，与原结算行为一致。 */
    private SkillOptions parseSkillOptions(JsonNode payload) {
        JsonNode options = payload.path("options");
        if (options.isMissingNode() || options.isNull()) {
            return SkillOptions.ALL;
        }
        JsonNode consume = options.path("consumeToken");
        JsonNode conditional = options.path("conditionalToken");
        return SkillOptions.of(
            consume.isMissingNode() || consume.isNull() ? null : consume.asBoolean(),
            conditional.isMissingNode() || conditional.isNull() ? null : conditional.asBoolean()
        );
    }
}
