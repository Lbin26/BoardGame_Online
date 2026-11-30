package org.dromara.throne.domain;

import org.dromara.throne.enums.LogType;

/** 战斗日志。 */
public record GameLogEntry(long timestamp, String playerId, String playerName, String message, LogType type) {
}
