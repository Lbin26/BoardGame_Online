package org.dromara.throne.domain;

import org.dromara.throne.enums.CardType;

import java.util.List;

/** 洗进牌库的卡牌实例，id 在实例化时生成，保证同名卡可同时存在多张。 */
public record CardInstance(
    String id,
    String defId,
    String name,
    CardType type,
    int cpCost,
    String description,
    List<CardEffectDef> effects,
    String upgradeTarget
) {
}
