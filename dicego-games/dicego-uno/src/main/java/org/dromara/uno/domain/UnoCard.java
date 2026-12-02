package org.dromara.uno.domain;

/**
 * UNO 牌：cardId 全局唯一（出牌时按 id 指定），color 为牌面颜色，
 * type 为牌型，number 仅 NUMBER 牌有效（0-9，其余 -1）。
 */
public record UnoCard(String cardId, Color color, Type type, int number) {

    public enum Color { RED, YELLOW, GREEN, BLUE, WILD }

    public enum Type { NUMBER, SKIP, REVERSE, DRAW2, WILD, WILD_DRAW4 }

    public static UnoCard number(String cardId, Color color, int number) {
        return new UnoCard(cardId, color, Type.NUMBER, number);
    }

    public static UnoCard action(String cardId, Color color, Type type) {
        return new UnoCard(cardId, color, type, -1);
    }

    public static UnoCard wild(String cardId, Type type) {
        return new UnoCard(cardId, Color.WILD, type, -1);
    }

    /** 万能牌（WILD / WILD_DRAW4）：颜色由出牌者指定，任意场合可出 */
    public boolean isWild() {
        return type == Type.WILD || type == Type.WILD_DRAW4;
    }

    /** 功能牌：SKIP / REVERSE / DRAW2 / WILD / WILD_DRAW4 */
    public boolean isAction() {
        return type != Type.NUMBER;
    }

    /** 计分：数字牌面值，功能牌 20，万能牌 50 */
    public int points() {
        return switch (type) {
            case NUMBER -> number;
            case SKIP, REVERSE, DRAW2 -> 20;
            case WILD, WILD_DRAW4 -> 50;
        };
    }

    /**
     * 跟牌校验：万能牌任意可出；其余按「当前有效颜色」或「同符号/数字」匹配。
     * top 为 null 表示初始翻牌阶段，无条件可出。
     */
    public boolean matches(UnoCard top, Color effectiveColor) {
        if (isWild()) return true;
        if (top == null) return true;
        Color target = top.isWild() ? effectiveColor : top.color();
        if (target == null || color == target) return true;
        if (top.isWild()) return false; // 万能牌没有数字/符号可跟，只能按染色后的颜色
        if (type == Type.NUMBER) {
            return top.type == Type.NUMBER && top.number == number;
        }
        return top.type == type;
    }
}
