package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.CardType;

import java.util.List;

/** 卡牌定义（配置态）。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CardDef(
    String id,
    String name,
    CardType type,
    int cpCost,
    String description,
    List<CardEffectDef> effects,
    String upgradeTarget
) {
    public List<CardEffectDef> effects() {
        return effects == null ? List.of() : effects;
    }
}
