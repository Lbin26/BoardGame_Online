package org.dromara.magicalathlete.engine;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 蛇形选序：2–6 人统一每人 4 名，选序长度由人数推导 */
class DraftOrderTest {

    @Test
    void normalThreePlayersSnakeBothBatches() {
        List<Integer> batch0 = DraftOrder.snake(3, 0);
        assertEquals(List.of(1, 2, 3, 3, 2, 1), batch0);
        assertEquals(batch0, DraftOrder.snake(3, 1), "两批选序相同");
    }

    @Test
    void everyPlayerCountGetsExactlyFourRacers() {
        for (int n = 2; n <= 6; n++) {
            List<Integer> batch = DraftOrder.snake(n, 0);
            assertEquals(2 * n, batch.size(), n + " 人局每批应有 2n 手");
            for (int i = 1; i <= n; i++) {
                final int seat = i;
                long count = List.of(DraftOrder.snake(n, 0), DraftOrder.snake(n, 1)).stream()
                    .flatMap(List::stream).filter(s -> s == seat).count();
                assertEquals(4, count, n + " 人局座位 " + seat + " 应恰好抽到 4 名");
            }
            assertEquals(4 * n, DraftOrder.totalPicks(n));
        }
    }

    @Test
    void twoPlayersUseSameSnakeAsOthers() {
        assertEquals(List.of(1, 2, 2, 1), DraftOrder.snake(2, 0));
        assertEquals(List.of(1, 2, 2, 1), DraftOrder.snake(2, 1));
        assertEquals(4, DraftOrder.poolSize(2));
        assertEquals(4, DraftOrder.racersPerPlayer(2));
    }

    @Test
    void poolAndRacerCounts() {
        for (int n = 2; n <= 6; n++) {
            assertEquals(2 * n, DraftOrder.poolSize(n));
            assertEquals(4, DraftOrder.racersPerPlayer(n));
        }
        assertEquals(2, DraftOrder.batchCount());
    }

    @Test
    void rejectInvalidPlayerCountAndBatch() {
        assertThrows(IllegalArgumentException.class, () -> DraftOrder.snake(1, 0));
        assertThrows(IllegalArgumentException.class, () -> DraftOrder.snake(7, 0));
        assertThrows(IllegalArgumentException.class, () -> DraftOrder.snake(3, 2));
    }
}
