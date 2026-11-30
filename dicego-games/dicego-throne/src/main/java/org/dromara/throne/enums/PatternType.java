package org.dromara.throne.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 骰型匹配类型。 */
public enum PatternType {
    COUNT,
    EXACT_SET,
    ALL_DIFFERENT,
    STRAIGHT;

    @JsonCreator
    public static PatternType from(String value) {
        if (value == null) {
            throw new IllegalArgumentException("骰型不能为空");
        }
        return switch (value) {
            case "count", "COUNT" -> COUNT;
            case "exact_set", "EXACT_SET" -> EXACT_SET;
            case "all_different", "ALL_DIFFERENT" -> ALL_DIFFERENT;
            case "straight", "STRAIGHT" -> STRAIGHT;
            default -> throw new IllegalArgumentException("未知骰型: " + value);
        };
    }
}
