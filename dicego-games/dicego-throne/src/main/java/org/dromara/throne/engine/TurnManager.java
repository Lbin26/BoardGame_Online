package org.dromara.throne.engine;

import org.dromara.throne.enums.TurnPhase;

import java.util.List;
import java.util.Optional;

/**
 * 阶段机。源项目 phaseOrder 里有 DEFENSE 但永不进入，pendingAttack 也从未赋值；
 * 这里把 DEFENSE 从阶段链移除，防御在 SkillResolver 里自动结算。
 */
public class TurnManager {
    private static final List<TurnPhase> PHASE_ORDER = List.of(
        TurnPhase.UPKEEP,
        TurnPhase.INCOME,
        TurnPhase.MAIN_1,
        TurnPhase.ATTACK_ROLL,
        TurnPhase.MAIN_2,
        TurnPhase.DISCARD
    );

    private int index = 0;

    public TurnPhase current() {
        return index < 0 ? TurnPhase.GAME_OVER : PHASE_ORDER.get(index);
    }

    /** 进入下一阶段；返回 empty 表示本回合走完，同时把游标复位。 */
    public Optional<TurnPhase> advance() {
        if (isGameOver()) {
            return Optional.empty();
        }
        index++;
        if (index >= PHASE_ORDER.size()) {
            index = 0;
            return Optional.empty();
        }
        return Optional.of(current());
    }

    public void goTo(TurnPhase phase) {
        int target = PHASE_ORDER.indexOf(phase);
        if (target >= 0) {
            index = target;
        }
    }

    public void reset() {
        index = 0;
    }

    public void finish() {
        index = -1;
    }

    public boolean isGameOver() {
        return index < 0;
    }

    public static List<TurnPhase> phaseOrder() {
        return PHASE_ORDER;
    }
}
