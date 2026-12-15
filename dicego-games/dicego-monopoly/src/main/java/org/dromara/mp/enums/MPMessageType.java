package org.dromara.mp.enums;

import lombok.Getter;

/**
 * 大富翁专属 WS 消息：client→server 为 START_GAME / ROLL / BUY / PASS / BUILD /
 * USE_GET_OUT_CARD / PAY_JAIL_FINE / END_TURN，其余为服务端下行。
 * 大富翁无隐藏手牌，STATE_SYNC 中立群发即可（与爆炸猫不同）。
 */
@Getter
public enum MPMessageType {

    START_GAME("开始对局"),
    ROLL("掷骰移动并结算"),
    BUY("购买当前地产"),
    PASS("放弃购买"),
    BUILD("建房/升级酒店"),
    USE_GET_OUT_CARD("使用免狱卡出狱"),
    PAY_JAIL_FINE("付保释金出狱"),
    END_TURN("结束回合"),

    STATE_SYNC("全量状态同步"),
    ACTION_EVENT("动作公开事件"),
    GAME_OVER("游戏结束"),
    ACTION_REJECT("动作被拒绝");

    private final String desc;

    MPMessageType(String desc) {
        this.desc = desc;
    }
}
