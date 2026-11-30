package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.EffectTarget;
import org.dromara.throne.enums.SkillEffectType;

/** 技能的效果说明（展示用）；真正的数值结算放在 SkillDefinition 的专用字段里。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SkillEffect(
    SkillEffectType type,
    Integer value,
    EffectTarget target,
    String description
) {
}
