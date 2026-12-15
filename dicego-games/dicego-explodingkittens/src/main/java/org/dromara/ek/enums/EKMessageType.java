package org.dromara.ek.enums;

import lombok.Getter;

/**
 * 爆炸猫专属 WS 消息：client→server 为 START_GAME / PLAY_ACTION / PLAY_COMBO / END_TURN / DEFUSE，
 * 其余为服务端下行（STATE_SYNC 按收件人个性化，避免泄露他人手牌与私有摸牌信息）。
 */
@Getter
public enum EKMessageType {

    START_GAME("开始对局"),
    PLAY_ACTION("打功能牌"),
    PLAY_COMBO("打猫卡组合"),
    END_TURN("结束行动并摸牌"),
    DEFUSE("拆弹并插回"),

    STATE_SYNC("全量状态同步（个性化）"),
    PRIVATE_INFO("私有信息（预见/偷牌，仅本人）"),
    ACTION_EVENT("动作公开事件"),
    GAME_OVER("游戏结束"),
    ACTION_REJECT("动作被拒绝");

    private final String desc;

    EKMessageType(String desc) {
        this.desc = desc;
    }
}
