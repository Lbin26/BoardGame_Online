package org.dromara.throne.domain;

/**
 * 释放技能时玩家可选是否启用的指示物效果。
 * 默认全开，与旧客户端行为一致；前端确认弹窗可逐项关闭。
 */
public record SkillOptions(boolean consumeToken, boolean conditionalToken) {

    public static final SkillOptions ALL = new SkillOptions(true, true);

    public static SkillOptions of(Boolean consumeToken, Boolean conditionalToken) {
        return new SkillOptions(
            consumeToken == null || consumeToken,
            conditionalToken == null || conditionalToken
        );
    }
}
