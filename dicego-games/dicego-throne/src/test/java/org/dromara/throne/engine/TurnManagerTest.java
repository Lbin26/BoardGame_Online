package org.dromara.throne.engine;

import org.dromara.throne.enums.TurnPhase;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TurnManagerTest {

    @Test
    void walksSixPhasesWithoutDefense() {
        assertFalse(TurnManager.phaseOrder().contains(TurnPhase.DEFENSE));
        TurnManager manager = new TurnManager();
        assertEquals(TurnPhase.UPKEEP, manager.current());

        assertEquals(TurnPhase.INCOME, manager.advance().orElseThrow());
        assertEquals(TurnPhase.MAIN_1, manager.advance().orElseThrow());
        assertEquals(TurnPhase.ATTACK_ROLL, manager.advance().orElseThrow());
        assertEquals(TurnPhase.MAIN_2, manager.advance().orElseThrow());
        assertEquals(TurnPhase.DISCARD, manager.advance().orElseThrow());
        assertTrue(manager.advance().isEmpty(), "DISCARD 后回合结束");
        assertEquals(TurnPhase.UPKEEP, manager.current(), "游标自动复位");
    }

    @Test
    void canJumpResetAndFinish() {
        TurnManager manager = new TurnManager();
        manager.goTo(TurnPhase.ATTACK_ROLL);
        assertEquals(TurnPhase.ATTACK_ROLL, manager.current());
        manager.reset();
        assertEquals(TurnPhase.UPKEEP, manager.current());
        manager.finish();
        assertEquals(TurnPhase.GAME_OVER, manager.current());
        assertTrue(manager.advance().isEmpty());
    }
}
