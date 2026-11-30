package org.dromara.throne.enums;

/**
 * 回合阶段。DEFENSE 仅保留协议兼容值，不进入实际阶段链——
 * 源项目把 pendingAttack 声明后从未赋值，防御结算实际在技能结算里自动完成。
 */
public enum TurnPhase {
    UPKEEP,
    INCOME,
    MAIN_1,
    ATTACK_ROLL,
    DEFENSE,
    MAIN_2,
    DISCARD,
    GAME_OVER
}
