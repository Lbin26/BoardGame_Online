package org.dromara.throne.handler;

import org.dromara.game.common.room.GameRoomManager;
import org.dromara.throne.config.HeroRegistry;
import org.dromara.throne.enums.TokenType;
import org.dromara.throne.manager.ThroneMatchRoom;
import org.dromara.throne.service.ThroneMatchRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** 协议层单测：用真实房间 + 真实规则内核，只 mock WebSocketSession。 */
class ThroneWebSocketHandlerTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static Random fixedRandom() {
        return new Random() {
            @Override
            public int nextInt(int bound) {
                if (bound == 6) return 0;   // 全部掷出 1 → 火法 5 个火焰面
                if (bound == 2) return 1;   // Collections.shuffle 保持 alice 先手
                return super.nextInt(bound);
            }
        };
    }

    private GameRoomManager<ThroneMatchRoom> roomManager;
    private ThroneMatchRecorder matchRecorder;
    private ThroneWebSocketHandler handler;
    private ThroneMatchRoom room;
    private WebSocketSession alice;
    private WebSocketSession bob;

    @BeforeEach
    void setUp() throws Exception {
        roomManager = new GameRoomManager<>(id -> new ThroneMatchRoom(id, "alice", fixedRandom()));
        matchRecorder = mock(ThroneMatchRecorder.class);
        handler = new ThroneWebSocketHandler(roomManager, matchRecorder);
        room = roomManager.createRoom("alice", id -> new ThroneMatchRoom(id, "alice", fixedRandom()));
        room.takeSeat("alice", 1);
        room.takeSeat("bob", 2);
        room.selectHero("alice", HeroRegistry.FIRE_MAGE);

        alice = session("alice");
        bob = session("bob");
        handler.afterConnectionEstablished(alice);
        handler.afterConnectionEstablished(bob);
        clear(alice);
        clear(bob);
    }

    private WebSocketSession session(String name) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getUri()).thenReturn(URI.create(
            "ws://localhost/ws/dice-throne?roomId=" + room.getRoomId() + "&playerName=" + name));
        when(session.getAttributes()).thenReturn(new HashMap<>());
        when(session.isOpen()).thenReturn(true);
        return session;
    }

    private void clear(WebSocketSession session) {
        clearInvocations(session);
    }

    private void send(WebSocketSession session, String type, String payload) throws Exception {
        handler.handleTextMessage(session, new TextMessage(
            "{\"type\":\"" + type + "\",\"payload\":" + payload + "}"));
    }

    private JsonNode received(WebSocketSession session, String type) throws Exception {
        List<JsonNode> found = new ArrayList<>();
        var captor = org.mockito.ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeast(0)).sendMessage(captor.capture());
        for (TextMessage msg : captor.getAllValues()) {
            JsonNode node = JSON.readTree(msg.getPayload());
            if (type.equals(node.path("type").asText())) {
                found.add(node);
            }
        }
        return found.isEmpty() ? null : found.get(found.size() - 1);
    }

    @Test
    void selectHeroBroadcastsNeutralSeatChange() throws Exception {
        send(bob, "SELECT_HERO", "{\"heroId\":\"iron-sentinel\"}");
        JsonNode seatChange = received(alice, "SEAT_CHANGED");
        assertNotNull(seatChange);
        JsonNode bobSeat = seatChange.path("payload").path("room").path("seats").get(1);
        assertEquals("bob", bobSeat.path("name").asText());
        assertEquals("iron-sentinel", bobSeat.path("heroId").asText());
    }

    @Test
    void startGameSendsPersonalizedhands() throws Exception {
        room.selectHero("bob", HeroRegistry.IRON_SENTINEL);
        send(alice, "START_GAME", "{}");

        JsonNode aliceStart = received(alice, "GAME_START");
        JsonNode bobStart = received(bob, "GAME_START");
        assertNotNull(aliceStart);
        assertNotNull(bobStart);

        JsonNode aliceSelf = aliceStart.path("payload").path("self");
        JsonNode bobSelf = bobStart.path("payload").path("self");
        assertEquals("alice", aliceSelf.path("id").asText());
        assertEquals("bob", bobSelf.path("id").asText());
        assertEquals(4, aliceSelf.path("hand").size());
        assertEquals(4, bobSelf.path("hand").size());
        assertNotEquals(aliceSelf.path("hand").toString(), bobSelf.path("hand").toString());

        JsonNode publicPlayer = bobStart.path("payload").path("gameState")
            .path("players").path("alice");
        assertTrue(publicPlayer.path("handSize").asInt() > 0);
        assertTrue(publicPlayer.path("hand").isMissingNode(), "公共状态不得泄漏手牌内容");
    }

    @Test
    void rollAndSkillFlowRejectsOutOfTurnPlayer() throws Exception {
        room.selectHero("bob", HeroRegistry.IRON_SENTINEL);
        send(alice, "START_GAME", "{}");
        clear(alice);
        clear(bob);

        send(bob, "ROLL_DICE", "{}");
        JsonNode reject = received(bob, "ACTION_REJECT");
        assertNotNull(reject);
        assertEquals("ACTION_REJECTED", reject.path("payload").path("reason").asText());
        assertNull(received(bob, "DICE_RESULT"));

        send(alice, "ADVANCE_PHASE", "{}");
        send(alice, "ADVANCE_PHASE", "{}");
        send(alice, "ADVANCE_PHASE", "{}");
        send(alice, "ROLL_DICE", "{}");
        JsonNode dice = received(alice, "DICE_RESULT");
        assertNotNull(dice);
        assertEquals("火焰", dice.path("payload").path("faces").get(0).asText());

        send(alice, "PREVIEW_SKILL", "{\"skillId\":\"fireball\",\"targetId\":\"bob\"}");
        JsonNode preview = received(alice, "SKILL_PREVIEW");
        assertNotNull(preview);
        assertEquals("fireball", preview.path("payload").path("skillId").asText());
        assertEquals(10, preview.path("payload").path("damageMin").asInt());

        send(alice, "DECLARE_SKILL", "{\"skillId\":\"fireball\",\"targetId\":\"bob\"}");
        JsonNode result = received(alice, "SKILL_RESULT");
        assertNotNull(result);
        assertEquals(10, result.path("payload").path("damage").asInt());
        assertEquals(40, room.engine().player("bob").hp());
        assertNotNull(received(bob, "STATE_SYNC"));
    }

    private int count(WebSocketSession session, String type) throws Exception {
        var captor = org.mockito.ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeast(0)).sendMessage(captor.capture());
        int n = 0;
        for (TextMessage msg : captor.getAllValues()) {
            if (type.equals(JSON.readTree(msg.getPayload()).path("type").asText())) {
                n++;
            }
        }
        return n;
    }

    @Test
    void disconnectFlagsPlayerAndReconnectRestoresView() throws Exception {
        room.selectHero("bob", HeroRegistry.IRON_SENTINEL);
        send(alice, "START_GAME", "{}");
        assertFalse(room.engine().player("alice").isDisconnected());

        handler.afterConnectionClosed(alice, CloseStatus.NORMAL);
        assertTrue(room.engine().player("alice").isDisconnected());
        assertFalse(room.toVO(null).seats().get(0).online());

        WebSocketSession aliceAgain = session("alice");
        handler.afterConnectionEstablished(aliceAgain);
        assertFalse(room.engine().player("alice").isDisconnected(), "重连清除 disconnected 标记");
        assertNotNull(received(aliceAgain, "PLAYER_JOINED"), "重连推本人视角快照");
        assertTrue(received(aliceAgain, "PLAYER_JOINED").path("payload")
            .path("snapshot").path("started").asBoolean());
    }

    @Test
    void gameOverIsSettledOnceAndRecordsResult() throws Exception {
        room.selectHero("bob", HeroRegistry.IRON_SENTINEL);
        send(alice, "START_GAME", "{}");
        room.engine().player("bob").takeDamage(50);
        assertNotNull(room.engine().checkGameOver());

        handler.checkGameOver(room.getRoomId(), room);
        handler.checkGameOver(room.getRoomId(), room);

        verify(matchRecorder, times(1)).onFinish(eq(room), any());
        assertEquals(1, count(alice, "GAME_OVER"), "终局消息只广播一次");
    }

    @Test
    void upkeepBurnDeathAlsoSettlesAtHandlerLevel() throws Exception {
        room.selectHero("bob", HeroRegistry.IRON_SENTINEL);
        send(alice, "START_GAME", "{}");
        room.engine().player("bob").takeDamage(48);
        room.engine().player("bob").addToken(TokenType.BURN, 1, 2);

        for (int i = 0; i < 6; i++) {
            send(alice, "ADVANCE_PHASE", "{}");
        }

        assertNotNull(received(alice, "GAME_OVER"), "维持阶段灼烧致死也要触发终局结算");
        verify(matchRecorder, times(1)).onFinish(eq(room), any());
    }

    @Test
    void timedOutAutoActionIsBroadcastToAllSeats() throws Exception {
        room.selectHero("bob", HeroRegistry.IRON_SENTINEL);
        send(alice, "START_GAME", "{}");
        clear(alice);
        clear(bob);
        room.engine().resetDeadline(System.currentTimeMillis() - 30_000);

        var action = room.autoAction(System.currentTimeMillis());
        assertTrue(action.isPresent());
        handler.broadcastAutoAction(room.getRoomId(), room, action.get());

        assertNotNull(received(alice, "AUTO_ACTION"));
        assertNotNull(received(bob, "AUTO_ACTION"));
        assertNotNull(received(alice, "STATE_SYNC"), "托管后仍下发本人视角快照");
        assertNull(received(alice, "GAME_OVER"), "非终局的托管不应触发结算");
    }

    @Test
    void nonSeatedSpectatorCannotAct() throws Exception {
        WebSocketSession spectator = session("spectator");
        handler.afterConnectionEstablished(spectator);
        clear(spectator);
        send(spectator, "ADVANCE_PHASE", "{}");
        JsonNode reject = received(spectator, "ACTION_REJECT");
        assertNotNull(reject);
        assertTrue(reject.path("payload").path("message").asText().contains("入座"));
        verify(spectator, atLeast(0)).close(any(CloseStatus.class));
    }
}
