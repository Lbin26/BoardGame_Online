package org.dromara.throne.domain;

import java.util.List;

/** 对手可见状态：只有手牌数量，没有手牌内容。 */
public record PlayerPublicState(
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
    boolean disconnected
) {
}
