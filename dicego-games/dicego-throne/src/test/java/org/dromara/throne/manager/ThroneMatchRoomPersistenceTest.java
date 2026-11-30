package org.dromara.throne.manager;

import org.dromara.throne.config.HeroRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 战绩写入前置条件：同局 user_id 不能重复，否则 game_match_player 唯一键冲突。 */
class ThroneMatchRoomPersistenceTest {

    @Test
    void 同一账号多开多昵称只有首个绑定真实用户() {
        ThroneMatchRoom room = new ThroneMatchRoom("M4P1", "p1", 3);
        room.takeSeat("p1", 1);
        room.takeSeat("p2", 2);
        room.takeSeat("p3", 3);
        room.bindUser("p1", 777L);
        room.bindUser("p2", 777L);
        room.bindUser("p3", 777L);
        room.selectHero("p1", HeroRegistry.FIRE_MAGE);
        room.selectHero("p2", HeroRegistry.IRON_SENTINEL);
        room.selectHero("p3", HeroRegistry.FIRE_MAGE);

        assertTrue(room.startGame());
        assertEquals(777L, room.boundUserIdOf("p1"));
        assertEquals(-2L, room.boundUserIdOf("p2"));
        assertEquals(-3L, room.boundUserIdOf("p3"));
        assertEquals(0L, room.userIdOf("p2") == null ? 0L : room.userIdOf("p2"));
    }
}
