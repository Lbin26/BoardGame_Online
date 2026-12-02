package org.dromara.uno.domain.bo;

import lombok.Data;

/**
 * 出牌请求：cardId 指定手牌，chosenColor 为万能牌染色（RED/YELLOW/GREEN/BLUE），
 * calledUno 表示出完这张牌只剩 1 张时已喊 UNO。
 */
@Data
public class UnoPlayBO {
    private String cardId;
    private String chosenColor;
    private boolean calledUno;
}
