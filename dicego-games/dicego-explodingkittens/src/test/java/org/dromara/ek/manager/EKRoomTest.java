package org.dromara.ek.manager;

import org.dromara.ek.domain.vo.EKRoomVO;
import org.dromara.ek.domain.vo.EKSnapshotVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 房间层集成测试：重点验证「按收件人个性化快照」——本人手牌完整、他人只给张数、
 * 旁观者看不到任何手牌。这是爆炸猫最关键的隐藏信息防泄漏点，纯引擎单测覆盖不到。
 */
class EKRoomTest {

    private static EKRoom room3() {
        EKRoom room = new EKRoom("R1", "P1", 3);
        assertEquals(EKRoom.SeatResult.SUCCESS, room.takeSeat("P1", 1));
        assertEquals(EKRoom.SeatResult.SUCCESS, room.takeSeat("P2", 2));
        assertEquals(EKRoom.SeatResult.SUCCESS, room.takeSeat("P3", 3));
        return room;
    }

    @Test
    void startGame_onlyHostAndEnoughPlayers() {
        EKRoom room = room3();
        assertEquals(EKRoom.StartResult.NOT_HOST, room.startGame("P2", 42L), "非房主不能开局");
        assertEquals(EKRoom.StartResult.SUCCESS, room.startGame("P1", 42L));
        assertEquals(EKRoom.StartResult.NOT_WAITING, room.startGame("P1", 42L), "不能重复开局");
        assertNotNull(room.getBoard());
        assertEquals(42L, room.getSeed());
    }

    @Test
    void waitingSnapshot_hasNoDeckInfo() {
        EKRoom room = room3();
        EKSnapshotVO snap = room.snapshot("P1");
        assertEquals("WAITING", snap.status());
        assertEquals("WAITING", snap.phase());
        assertEquals(0, snap.drawPileSize(), "未开局牌堆为 0");
        assertEquals(3, snap.players().size());
        assertTrue(snap.players().stream().allMatch(p -> p.hand() == null), "未开局无人有手牌");
    }

    @Test
    void personalizedSnapshot_selfSeesHand_othersOnlyCount() {
        EKRoom room = room3();
        assertEquals(EKRoom.StartResult.SUCCESS, room.startGame("P1", 100L));

        // 房主 P1 视角：自己的 hand 非 null 且为 7 张，P2/P3 的 hand 必须为 null
        EKSnapshotVO p1view = room.snapshot("P1");
        assertEquals("PLAYING", p1view.status());
        EKSnapshotVO.PlayerVO p1inP1 = player(p1view, 1);
        EKSnapshotVO.PlayerVO p2inP1 = player(p1view, 2);
        EKSnapshotVO.PlayerVO p3inP1 = player(p1view, 3);
        assertNotNull(p1inP1.hand(), "本人必须看到自己的手牌");
        assertEquals(7, p1inP1.hand().size(), "起手 7 张");
        assertEquals(p1inP1.hand().size(), p1inP1.cardCount(), "cardCount 与手牌数一致");
        assertNull(p2inP1.hand(), "绝不能看到 P2 的手牌");
        assertNull(p3inP1.hand(), "绝不能看到 P3 的手牌");
        assertTrue(p2inP1.cardCount() > 0, "他人只暴露张数");

        // P2 视角反过来：只有 P2 自己可见
        EKSnapshotVO p2view = room.snapshot("P2");
        assertNull(player(p2view, 1).hand(), "P2 不能看到 P1 手牌");
        assertNotNull(player(p2view, 2).hand());
        assertNull(player(p2view, 3).hand());
    }

    @Test
    void spectatorSnapshot_seesNoHands() {
        EKRoom room = room3();
        room.startGame("P1", 7L);
        EKSnapshotVO view = room.snapshot(" spectator ");
        assertTrue(view.players().stream().allMatch(p -> p.hand() == null),
            "旁观者看不到任何人的手牌");
        EKSnapshotVO nullView = room.snapshot(null);
        assertTrue(nullView.players().stream().allMatch(p -> p.hand() == null));
    }

    @Test
    void deckOrderNeverInSnapshot() {
        EKRoom room = room3();
        room.startGame("P1", 2024L);
        EKSnapshotVO view = room.snapshot("P1");
        // 快照 record 的字段里只能有 drawPileSize(int)，不得有任何牌堆内容字段
        boolean hasDeckContent = List.of(EKSnapshotVO.class.getRecordComponents()).stream()
            .anyMatch(c -> c.getType() == List.class && !c.getName().equals("players")
                && !c.getName().equals("rankings"));
        assertFalse(hasDeckContent, "快照不得包含牌堆/私有牌等额外列表字段");
        assertTrue(view.drawPileSize() > 0);
    }

    @Test
    void seatManagement() {
        EKRoom room = new EKRoom("R2", "P1", 2);
        assertEquals(EKRoom.SeatResult.SUCCESS, room.takeSeat("P1", null));
        assertEquals(EKRoom.SeatResult.SUCCESS, room.takeSeat("P2", null));
        assertEquals(EKRoom.SeatResult.ROOM_FULL, room.takeSeat("P3", null), "满员拒绝");
        assertEquals(Integer.valueOf(1), room.seatOf("P1"));
        assertEquals(Integer.valueOf(2), room.seatOf("P2"));
        EKRoomVO vo = room.toVO("P1");
        assertEquals(1, vo.mySeatNo(), "VO 应带本人座位号");
        assertTrue(room.standUp("P2"));
        assertEquals(1, room.seatedCount());
    }

    private static EKSnapshotVO.PlayerVO player(EKSnapshotVO snap, int seatNo) {
        return snap.players().stream()
            .filter(p -> p.seatNo() == seatNo)
            .findFirst().orElseThrow();
    }
}
