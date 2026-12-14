package org.dromara.root.enums;

import lombok.Getter;

/**
 * 茂林源记专属 WS 消息。公共类型（房间/聊天/心跳/胜负/错误）走 GameMessageType。
 * client→server：START_GAME / SETUP_CHOICE / ACTION / END_TURN / CONFIRM_PHASE；其余为服务端下行。
 */
@Getter
public enum RootMessageType {

    START_GAME("房主开局"),
    SETUP_CHOICE("开局布置选择"),
    ACTION("执行派系行动"),
    END_TURN("结束当前回合"),
    CONFIRM_PHASE("确认黎明或夜晚"),

    STATE_SYNC("按人定制的全量快照"),
    ACTION_REJECT("动作被拒绝");

    private final String desc;

    RootMessageType(String desc) {
        this.desc = desc;
    }
}
