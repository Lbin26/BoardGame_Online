package org.dromara.ludo.enums;

import lombok.Getter;

/**
 * 飞行棋专属 WS 消息（各游戏自建枚举，公共层只留房间/聊天/心跳/胜负）。
 * client→server：START_GAME / ROLL / SELECT_PIECE；其余为服务端下行。
 */
@Getter
public enum LudoMessageType {

    START_GAME("开始对局"),
    ROLL("掷骰"),
    SELECT_PIECE("选择棋子"),

    STATE_SYNC("全量状态同步"),
    DICE_RESULT("掷骰结果"),
    MOVE_RESULT("移动结果"),
    PIECE_CAPTURED("棋子被撞回机场"),
    GAME_OVER("游戏结束"),
    ACTION_REJECT("动作被拒绝");

    private final String desc;

    LudoMessageType(String desc) {
        this.desc = desc;
    }
}
