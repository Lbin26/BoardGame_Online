package org.dromara.root.enums;

import lombok.Getter;

/**
 * 茂林源记四大基础派系。座位号与派系一一对应：入座即选派系，
 * 4 个座位固定为猫侯爵 / 鹰王朝 / 林地联盟 / 流浪者，避免同局重复选派系。
 */
@Getter
public enum RootFaction {

    MARQUISE(1, "猫侯爵", "Marquise de Cat", "#d98c3f", "工坊", "建造与采集，工业扩张"),
    EYRIE(2, "鹰王朝", "Eyrie Dynasties", "#3f7fd9", "巢穴", "连携行动，声望飞涨"),
    ALLIANCE(3, "林地联盟", "Woodland Alliance", "#4a9e4a", "同情", "煽动叛乱，根基扩张"),
    VAGABOND(4, "流浪者", "The Vagabond", "#c9a227", "物品", "探索遗迹，独行得分");

    private final int seatNo;
    private final String name;
    private final String en;
    private final String color;
    private final String craftingPiece;
    private final String desc;

    RootFaction(int seatNo, String name, String en, String color, String craftingPiece, String desc) {
        this.seatNo = seatNo;
        this.name = name;
        this.en = en;
        this.color = color;
        this.craftingPiece = craftingPiece;
        this.desc = desc;
    }

    public static RootFaction ofSeat(int seatNo) {
        for (RootFaction f : values()) {
            if (f.seatNo == seatNo) return f;
        }
        return null;
    }

    public static RootFaction ofCode(String code) {
        if (code == null) return null;
        for (RootFaction f : values()) {
            if (f.name().equalsIgnoreCase(code)) return f;
        }
        return null;
    }
}
