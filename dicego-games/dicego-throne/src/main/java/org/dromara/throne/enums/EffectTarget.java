package org.dromara.throne.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 效果目标。把源项目技能侧的 enemy/any 与手牌侧的 enemy 统一到 TARGET。 */
public enum EffectTarget {
    SELF,
    TARGET,
    ALL_OPPONENTS;

    @JsonCreator
    public static EffectTarget from(String value) {
        if (value == null) {
            return TARGET;
        }
        return switch (value) {
            case "self", "SELF" -> SELF;
            case "allOpponents", "ALL_OPPONENTS" -> ALL_OPPONENTS;
            default -> TARGET;
        };
    }
}
