package org.dromara.throne.domain;

/**
 * 超时托管的一步动作描述。只用于广播提示与日志，不改变规则判定结果。
 *
 * @param playerId 被托管的玩家（playerName）
 * @param action   ROLL / SKILL / ADVANCE
 * @param detail   人类可读的动作摘要
 */
public record AutoAction(String playerId, String action, String detail) {
}
