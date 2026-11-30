package org.dromara.throne.manager;

import org.dromara.throne.enums.TurnPhase;

/** 阶段推进结果。roundOver=true 时 phase 为 null，轮到 nextPlayerId。 */
public record PhaseChange(TurnPhase phase, boolean roundOver, String nextPlayerId) {
}
