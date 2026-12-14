package org.dromara.root.enums;

import lombok.Getter;

/**
 * 茂林源记对局行动：沿用原 GATHER / CRAFT / BATTLE 名称，扩展到地图上的
 * 移动、建造、放置同情与支配卡。全部行动在同一个 ACTION 协议上传输，
 * WS 层只需解析 payload 里的 clearingId / cardKey 等可选参数。
 */
@Getter
public enum RootAction {

    GATHER("搜刮", "在己方控制的清空地搜刮，抽 1 张牌"),
    CRAFT("制作", "消耗手牌 + 己方制作件，制作卡牌得分"),
    BATTLE("战斗", "在相邻清空地发起双骰对抗"),
    MOVE("行军", "沿道路移动任意棋子；起点或终点至少一处为己方统治"),
    BUILD("建造", "在己方统治的清空地放置建筑"),
    PLACE("布置", "在清空地放置士兵 / 同情标记"),
    DOMINANCE("支配", "满足条件时激活支配卡，改用支配胜利条件");

    private final String name;
    private final String desc;

    RootAction(String name, String desc) {
        this.name = name;
        this.desc = desc;
    }

    public static RootAction of(String code) {
        if (code == null) return null;
        for (RootAction a : values()) {
            if (a.name().equalsIgnoreCase(code)) return a;
        }
        return null;
    }
}
