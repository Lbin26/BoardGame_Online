package org.dromara.throne.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 战斗日志类型。 */
public enum LogType {
    ACTION,
    DAMAGE,
    SKILL,
    SYSTEM,
    DEFENSE;

    @JsonCreator
    public static LogType from(String value) {
        if (value == null) {
            return SYSTEM;
        }
        return switch (value) {
            case "action" -> ACTION;
            case "damage" -> DAMAGE;
            case "skill" -> SKILL;
            case "defense" -> DEFENSE;
            default -> SYSTEM;
        };
    }
}
