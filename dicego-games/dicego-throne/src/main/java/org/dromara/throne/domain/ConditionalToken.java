package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.EffectTarget;
import org.dromara.throne.enums.TokenType;

/** 条件触发指示物：命中指定骰面时对目标施加。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ConditionalToken(
    String triggerFace,
    TokenType tokenType,
    int stacks,
    EffectTarget target
) {
}
