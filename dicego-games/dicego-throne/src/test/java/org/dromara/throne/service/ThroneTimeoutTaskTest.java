package org.dromara.throne.service;

import org.dromara.game.common.room.GameRoomManager;
import org.dromara.throne.config.HeroRegistry;
import org.dromara.throne.config.ThroneConstants;
import org.dromara.throne.enums.TurnPhase;
import org.dromara.throne.handler.ThroneWebSocketHandler;
import org.dromara.throne.manager.ThroneMatchRoom;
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
import static org.mockito.Mockito.*;

/** 超时任务单测：直接驱动 tick()，不依赖真实时钟调度。 */
class ThroneTimeoutTaskTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static Random fixedRandom() {
        return new Random() {
            @Override
            public int nextInt(int bound) {
                if (bound == 6) return 0;
                if (bound == 2) return 1;
                return super.nextInt(bound);
            }
        };
    }

    private ThroneMatchRoom startedRoom(GameRoomManager<ThroneMatchRoom> manager) {
        ThroneMatchRoom room = manager.createRoom("alice",
            id -> new ThroneMatchRoom(id, "alice", fixedRandom()));
        room.takeSeat("alice", 1);
        room.takeSeat("bob", 2);
        room.selectHero("alice", HeroRegistry.FIRE_MAGE);
        room.selectHero("bob", HeroRegistry.IRON_SENTINEL);
        assertTrue(room.startGame());
        return room;
    }

    private WebSocketSession session(ThroneMatchRoom room, String name) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getUri()).thenReturn(URI.create(
            "ws://localhost/ws/dice-throne?roomId=" + room.getRoomId() + "&playerName=" + name));
        when(session.getAttributes()).thenReturn(new HashMap<>());
        when(session.isOpen()).thenReturn(true);
        return session;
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
    void tickAutoAdvancesAfterDeadlineAndBroadcasts() throws Exception {
        GameRoomManager<ThroneMatchRoom> manager = new GameRoomManager<>(
            id -> new ThroneMatchRoom(id, "alice", fixedRandom()));
        ThroneWebSocketHandler handler = new ThroneWebSocketHandler(manager, mock(ThroneMatchRecorder.class));
        ThroneMatchRoom room = startedRoom(manager);
        WebSocketSession alice = session(room, "alice");
        handler.afterConnectionEstablished(alice);
        clearInvocations(alice);

        room.engine().resetDeadline(System.currentTimeMillis() - 30_000);
        new ThroneTimeoutTask(manager, handler).tick();

        JsonNode auto = received(alice, "AUTO_ACTION");
        assertNotNull(auto);
        assertEquals("alice", auto.path("payload").path("playerId").asText());
        assertEquals("ADVANCE", auto.path("payload").path("action").asText());
        assertEquals(TurnPhase.INCOME, room.engine().phase());
        assertNotNull(received(alice, "STATE_SYNC"));
    }

    @Test
    void disconnectShortensActivePlayerDeadlineAndFlagsHim() throws Exception {
        GameRoomManager<ThroneMatchRoom> manager = new GameRoomManager<>(
            id -> new ThroneMatchRoom(id, "alice", fixedRandom()));
        ThroneWebSocketHandler handler = new ThroneWebSocketHandler(manager, mock(ThroneMatchRecorder.class));
        ThroneMatchRoom room = startedRoom(manager);
        WebSocketSession alice = session(room, "alice");
        handler.afterConnectionEstablished(alice);

        long before = room.engine().actionDeadlineAt();
        handler.afterConnectionClosed(alice, CloseStatus.NORMAL);
        long after = room.engine().actionDeadlineAt();

        assertTrue(after < before, "断线应提前当前行动者的截止时间");
        assertTrue(after <= System.currentTimeMillis() + ThroneConstants.DISCONNECT_GRACE_MS + 200);
        assertTrue(room.engine().player("alice").isDisconnected());
        assertTrue(room.engine().gameState().players().get("alice").disconnected());
    }
}
