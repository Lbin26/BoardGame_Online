package org.dromara.throne.controller;

import org.dromara.game.common.domain.bo.CreateRoomBO;
import org.dromara.game.common.room.GameRoomManager;
import org.dromara.throne.domain.bo.ThroneSeatBO;
import org.dromara.throne.domain.vo.ThroneRoomVO;
import org.dromara.throne.handler.ThroneWebSocketHandler;
import org.dromara.throne.manager.ThroneMatchRoom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ThroneControllerTest {
    private GameRoomManager<ThroneMatchRoom> manager;
    private ThroneController controller;
    private ThroneMatchRoom room;

    @BeforeEach
    void setUp() {
        manager = new GameRoomManager<>(id -> {
            throw new IllegalStateException("必须走 builder");
        });
        ThroneWebSocketHandler handler = new ThroneWebSocketHandler(manager,
            org.mockito.Mockito.mock(org.dromara.throne.service.ThroneMatchRecorder.class));
        controller = new ThroneController(manager, handler);

        CreateRoomBO bo = new CreateRoomBO();
        bo.setPlayerName("alice");
        Map<String, Object> created = controller.createRoom(bo, null);
        assertTrue((Boolean) created.get("success"));
        room = manager.getRoom(manager.listRoomIds().get(0));
        assertNotNull(room);
    }

    @Test
    void createRoomSeatsHostAtOne() {
        ThroneRoomVO vo = room.toVO("alice");
        assertEquals(1, vo.mySeatNo());
        assertEquals("alice", vo.seats().get(0).name());
        assertNull(vo.seats().get(1).name());
    }

    @Test
    void upToFourPlayersThenRoomFull() {
        ThroneSeatBO bob = new ThroneSeatBO();
        bob.setPlayerName("bob");
        Map<String, Object> result = controller.takeSeat(room.getRoomId(), bob, null);
        assertTrue((Boolean) result.get("success"));
        assertEquals(2, ((ThroneRoomVO) result.get("room")).mySeatNo());
        assertEquals(2, room.seatedCount());

        ThroneSeatBO carol = new ThroneSeatBO();
        carol.setPlayerName("carol");
        Map<String, Object> third = controller.takeSeat(room.getRoomId(), carol, null);
        assertTrue((Boolean) third.get("success"), "第三人应能入座");
        assertEquals(3, ((ThroneRoomVO) third.get("room")).mySeatNo());

        ThroneSeatBO dave = new ThroneSeatBO();
        dave.setPlayerName("dave");
        Map<String, Object> fourth = controller.takeSeat(room.getRoomId(), dave, null);
        assertTrue((Boolean) fourth.get("success"));
        assertEquals(4, room.seatedCount());

        ThroneSeatBO eve = new ThroneSeatBO();
        eve.setPlayerName("eve");
        Map<String, Object> rejected = controller.takeSeat(room.getRoomId(), eve, null);
        assertFalse((Boolean) rejected.get("success"));
        assertEquals("房间已满（最多 4 人）", rejected.get("error"));
    }

    @Test
    void getListAndStandUp() {
        ThroneSeatBO bob = new ThroneSeatBO();
        bob.setPlayerName("bob");
        controller.takeSeat(room.getRoomId(), bob, null);

        Map<String, Object> listed = controller.listRooms();
        assertEquals(1L, listed.get("waitingCount"));
        assertEquals(1, ((List<?>) listed.get("rooms")).size());

        Map<String, Object> found = controller.getRoom(room.getRoomId(), "bob");
        assertTrue((Boolean) found.get("success"));
        assertEquals(2, ((ThroneRoomVO) found.get("room")).mySeatNo());

        Map<String, Object> stood = controller.standUp(room.getRoomId(), bob);
        assertTrue((Boolean) stood.get("success"));
        assertEquals(1, room.seatedCount());
        assertFalse((Boolean) controller.standUp(room.getRoomId(), bob).get("success"));
    }

    @Test
    void missingRoomReturnsError() {
        assertFalse((Boolean) controller.getRoom("NOT_EXIST", null).get("success"));
        ThroneSeatBO bo = new ThroneSeatBO();
        bo.setPlayerName("bob");
        assertFalse((Boolean) controller.takeSeat("NOT_EXIST", bo, null).get("success"));
    }

    /** 大厅选 2 人建房：容量锁定，第三人不得入座，列表与快照都回传 2。 */
    @Test
    void capacityLockedAtCreation() {
        GameRoomManager<ThroneMatchRoom> mgr = new GameRoomManager<>(id -> {
            throw new IllegalStateException("必须走 builder");
        });
        ThroneWebSocketHandler handler = new ThroneWebSocketHandler(mgr,
            org.mockito.Mockito.mock(org.dromara.throne.service.ThroneMatchRecorder.class));
        ThroneController c = new ThroneController(mgr, handler);

        CreateRoomBO bo = new CreateRoomBO();
        bo.setPlayerName("host");
        bo.setMaxPlayers(2);
        Map<String, Object> created = c.createRoom(bo, null);
        assertTrue((Boolean) created.get("success"));
        ThroneMatchRoom two = mgr.getRoom(mgr.listRoomIds().get(0));
        assertEquals(2, two.getMaxPlayers());
        assertEquals(2, ((ThroneRoomVO) created.get("room")).maxPlayers());
        assertEquals(2, ((ThroneRoomVO) created.get("room")).seats().size());

        ThroneSeatBO guest = new ThroneSeatBO();
        guest.setPlayerName("guest");
        assertTrue((Boolean) c.takeSeat(two.getRoomId(), guest, null).get("success"));
        ThroneSeatBO third = new ThroneSeatBO();
        third.setPlayerName("third");
        Map<String, Object> rejected = c.takeSeat(two.getRoomId(), third, null);
        assertFalse((Boolean) rejected.get("success"));
        assertEquals("房间已满（最多 2 人）", rejected.get("error"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> listed = (List<Map<String, Object>>) c.listRooms().get("rooms");
        assertEquals(2, listed.get(0).get("maxPlayers"));
    }

    /** 越界容量在 Controller 层拦截，不落到 GameRoomManager 里抛异常。 */
    @Test
    void invalidCapacityRejected() {
        CreateRoomBO bo = new CreateRoomBO();
        bo.setPlayerName("alice");
        bo.setMaxPlayers(1);
        Map<String, Object> low = controller.createRoom(bo, null);
        assertFalse((Boolean) low.get("success"));
        assertEquals("房间容量必须 2-4", low.get("error"));

        bo.setMaxPlayers(5);
        Map<String, Object> high = controller.createRoom(bo, null);
        assertFalse((Boolean) high.get("success"));
        assertEquals("房间容量必须 2-4", high.get("error"));
    }
}
