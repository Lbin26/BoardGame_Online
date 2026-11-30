package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.EffectTarget;
import org.dromara.throne.enums.TokenType;

/** 技能附投骰的一档结果，由配置表驱动，避免 switch(skill.id)。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BonusRoll(
    int value,
    int damageBonus,
    TokenType tokenType,
    int stacks,
    EffectTarget target,
    String description
) {
}
