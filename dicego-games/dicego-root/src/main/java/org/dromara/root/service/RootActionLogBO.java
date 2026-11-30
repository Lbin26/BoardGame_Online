package org.dromara.root.service;

/**
 * 行动日志落库载荷：每次派系行动写一行，与 game_action_log 一一对应。
 */
public record RootActionLogBO(
    long matchId,
    int roundNo,
    int seatNo,
    long userId,
    String actionId,
    String actionType,
    String paramsJson,
    int stateVersion
) {
}
