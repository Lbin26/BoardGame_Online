package org.dromara.throne.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 卡牌类型：行动卡 / 技能升级卡。 */
public enum CardType {
    ACTION,
    UPGRADE;

    @JsonCreator
    public static CardType from(String value) {
        return "UPGRADE".equalsIgnoreCase(value) ? UPGRADE : ACTION;
    }
}
