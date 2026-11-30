package org.dromara.throne.domain;

import java.util.List;

/** 自己可见状态：在公开状态基础上多出完整手牌。 */
public record PlayerPrivateState(
    String id,
    String name,
    String heroId,
    int hp,
    int maxHp,
    int cp,
    int handSize,
    int deckSize,
    int discardSize,
    List<ActiveToken> tokens,
    List<String> upgrades,
    boolean disconnected,
    List<CardInstance> hand
) {
}
