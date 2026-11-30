package org.dromara.magicalathlete.engine;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 人数变体：轮抽统一每人 4 名，变体只改每场派出人数与总场次 */
class RaceVariantTest {

    @Test
    void variantParameters() {
        assertEquals(1, RaceVariant.NORMAL.racersPerSeat());
        assertEquals(2, RaceVariant.THREE_DOUBLE.racersPerSeat());
        assertEquals(2, RaceVariant.NORMAL.batchCount());
        assertEquals(2, RaceVariant.THREE_DOUBLE.batchCount(), "所有变体统一两批");
        assertEquals(6, RaceVariant.THREE_DOUBLE.poolSize(3));
        assertEquals(4, RaceVariant.THREE_DOUBLE.racersPerPlayer(3), "每人最多 4 名");
        assertEquals(6, RaceVariant.THREE_DOUBLE.laneCount(3));
        assertEquals(4, RaceVariant.NORMAL.totalRaces());
        assertEquals(2, RaceVariant.THREE_DOUBLE.totalRaces(), "双角色每场 2 名，4 名只够 2 场");
    }

    @Test
    void laneMappingIsBijective() {
        RaceVariant v = RaceVariant.THREE_DOUBLE;
        assertEquals(1, v.laneOf(1, 0));
        assertEquals(2, v.laneOf(1, 1));
        assertEquals(3, v.laneOf(2, 0));
        assertEquals(4, v.laneOf(2, 1));
        assertEquals(5, v.laneOf(3, 0));
        assertEquals(6, v.laneOf(3, 1));
        for (int lane = 1; lane <= 6; lane++) {
            int seat = v.seatOfLane(lane);
            int slot = v.slotOfLane(lane);
            assertEquals(lane, v.laneOf(seat, slot), "lane " + lane + " 往返一致");
        }
    }

    @Test
    void normalVariantLaneEqualsSeat() {
        assertEquals(2, RaceVariant.NORMAL.laneOf(2, 0));
        assertEquals(2, RaceVariant.NORMAL.seatOfLane(2));
        assertEquals(0, RaceVariant.NORMAL.slotOfLane(2));
        assertEquals(3, RaceVariant.NORMAL.laneCount(3));
    }

    @Test
    void variantIsOptInAndOnlyForThreePlayers() {
        assertEquals(RaceVariant.NORMAL, RaceVariant.of(3, null));
        assertEquals(RaceVariant.NORMAL, RaceVariant.of(3, "unknown"));
        assertEquals(RaceVariant.THREE_DOUBLE, RaceVariant.of(3, "THREE_DOUBLE"));
        assertEquals(RaceVariant.NORMAL, RaceVariant.of(4, "THREE_DOUBLE"), "4 人局不允许双角色");
        assertEquals(RaceVariant.TWO_PLAYER, RaceVariant.of(2, null));
        assertEquals(RaceVariant.TWO_PLAYER, RaceVariant.defaultOf(2));
        assertEquals(RaceVariant.NORMAL, RaceVariant.defaultOf(3));
    }

    @Test
    void doubleVariantDraftGivesFourCardsEach() {
        DraftSession s = new DraftSession(2026L, 3, RaceVariant.THREE_DOUBLE);
        int picks = 0;
        while (!s.finished()) {
            Integer seat = s.currentSeatNo();
            assertNotNull(seat);
            assertEquals(6, s.pickOrder().size(), "每批 6 手");
            String key = s.pool().isEmpty() ? null : s.pool().get(0).key();
            assertTrue(s.pick(seat, key).ok());
            picks++;
            assertTrue(picks <= 12, "两批共 12 手");
        }
        assertEquals(12, picks, "2 批 × 6 手 = 12 手");
        for (int seat = 1; seat <= 3; seat++) {
            assertEquals(4, s.hands().get(seat).size(), "每人 4 张");
        }
    }

    @Test
    void defaultDraftSessionKeepsTwoBatches() {
        DraftSession s = new DraftSession(2026L, 3);
        int picks = 0;
        while (!s.finished()) {
            String key = s.pool().isEmpty() ? null : s.pool().get(0).key();
            assertTrue(s.pick(s.currentSeatNo(), key).ok());
            picks++;
            assertTrue(picks <= 12, "普通 3 人局两批共 12 手");
        }
        assertEquals(12, picks);
        for (int seat = 1; seat <= 3; seat++) assertEquals(4, s.hands().get(seat).size());
    }

    @Test
    void everyVariantUsesSameSnakeOrder() {
        assertEquals(List.of(1, 2, 3, 3, 2, 1), RaceVariant.NORMAL.pickOrder(3, 0));
        assertEquals(RaceVariant.NORMAL.pickOrder(3, 1), RaceVariant.THREE_DOUBLE.pickOrder(3, 1));
        assertEquals(RaceVariant.NORMAL.pickOrder(2, 0), RaceVariant.TWO_PLAYER.pickOrder(2, 0));
    }
}
