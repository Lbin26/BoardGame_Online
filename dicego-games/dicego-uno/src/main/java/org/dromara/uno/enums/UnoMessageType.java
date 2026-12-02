package org.dromara.uno.enums;

import lombok.Getter;

/**
 * UNO 专属 WS 消息：client→server 为 START_GAME / PLAY_CARD / DRAW / CALL_UNO / CATCH_UNO，
 * 其余为服务端下行（STATE_SYNC 按收件人个性化，避免泄露他人手牌）。
 */
@Getter
public enum UnoMessageType {

    START_GAME("开始对局"),
    PLAY_CARD("出牌"),
    DRAW("抽牌"),
    CALL_UNO("喊 UNO"),
    CATCH_UNO("抓喊 UNO"),

    STATE_SYNC("全量状态同步（个性化）"),
    CARD_PLAYED("出牌结果"),
    CARD_DRAWN("抽牌结果"),
    COLOR_CHOSEN("万能牌染色"),
    UNO_WINDOW("UNO 抓喊窗口"),
    UNO_CALLED("喊 UNO 通知"),
    UNO_CAUGHT("抓喊成功"),
    UNO_PENALTY("UNO 惩罚"),
    GAME_OVER("游戏结束"),
    ACTION_REJECT("动作被拒绝");

    private final String desc;

    UnoMessageType(String desc) {
        this.desc = desc;
    }
}
