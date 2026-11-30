package org.dromara.throne.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 卡牌效果类型。 */
public enum CardEffectType {
    DAMAGE,
    HEAL,
    DRAW,
    CP_GAIN,
    MODIFY_SKILL,
    APPLY_TOKEN,
    REMOVE_TOKEN;

    @JsonCreator
    public static CardEffectType from(String value) {
        if (value == null) {
            return DAMAGE;
        }
        return switch (value) {
            case "heal" -> HEAL;
            case "draw" -> DRAW;
            case "cpGain" -> CP_GAIN;
            case "modifySkill" -> MODIFY_SKILL;
            case "applyToken" -> APPLY_TOKEN;
            case "removeToken" -> REMOVE_TOKEN;
            default -> DAMAGE;
        };
    }
}
