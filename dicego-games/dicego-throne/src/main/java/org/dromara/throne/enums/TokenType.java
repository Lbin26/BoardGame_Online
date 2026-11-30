package org.dromara.throne.enums;

/**
 * 指示物类型。用枚举替代源项目的中文字符串 key，避免大小写/空格造成的隐式耦合。
 * label 保留中文原名供前端展示，JSON 配置里一律写枚举常量名。
 */
public enum TokenType {
    KNOCKDOWN("倒地"),
    BURN("灼烧"),
    FIRE_MASTERY("火焰专精"),
    STUN("眩晕"),
    ARMOR_BREAK("破甲"),
    IRON_WALL("铁壁"),
    TAUNT("嘲讽"),
    WEAKNESS("虚弱");

    private final String label;

    TokenType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
