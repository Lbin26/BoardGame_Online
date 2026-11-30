package org.dromara.throne.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 技能描述里的效果标签。结算逻辑由 SkillResolver 的数据字段驱动，这里仅保留展示语义。 */
public enum SkillEffectType {
    DAMAGE,
    HEAL,
    DRAW,
    CP_GAIN,
    AOE,
    ROLL_BONUS,
    CONDITIONAL_DAMAGE;

    @JsonCreator
    public static SkillEffectType from(String value) {
        if (value == null) {
            return DAMAGE;
        }
        return switch (value) {
            case "heal" -> HEAL;
            case "draw" -> DRAW;
            case "cpGain" -> CP_GAIN;
            case "aoe" -> AOE;
            case "rollBonus" -> ROLL_BONUS;
            case "conditional_damage" -> CONDITIONAL_DAMAGE;
            default -> DAMAGE;
        };
    }
}
