package org.dromara.mp.service;

/** 行动日志落库载荷：由房间在动作成功后构造，与 game_action_log 一一对应。 */
public record MPActionLogBO(
    Long matchId,
    int roundNo,
    int seatNo,
    long userId,
    String actionType,
    String actionId,
    String paramsJson,
    int stateVersion
) {
}
