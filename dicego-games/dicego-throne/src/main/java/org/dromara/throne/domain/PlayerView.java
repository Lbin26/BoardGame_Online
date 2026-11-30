package org.dromara.throne.domain;

/**
 * 按玩家下发的状态：gameState 是公共视图，self 才是自己的私有视图。
 * 平台层用 broadcastPersonalized 逐人下发这个对象，不要下发公共快照再让前端补手牌。
 */
public record PlayerView(String playerId, GameState gameState, PlayerPrivateState self) {
}
