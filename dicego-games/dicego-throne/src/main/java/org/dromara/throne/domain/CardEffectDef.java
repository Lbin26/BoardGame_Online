package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.CardEffectType;
import org.dromara.throne.enums.EffectTarget;
import org.dromara.throne.enums.TokenType;

/** 卡牌效果定义。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CardEffectDef(
    CardEffectType type,
    Integer value,
    EffectTarget target,
    TokenType tokenType
) {
}
