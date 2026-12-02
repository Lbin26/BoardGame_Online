package org.dromara.uno.service;

/**
 * 行动日志落库载荷：由房间在动作成功后构造，与 game_action_log 一一对应。
 * actionType 包括 PLAY_CARD / DRAW / CALL_UNO / COLOR_CHOSEN / UNO_PENALTY。
 */
public record UnoActionLogBO(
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
