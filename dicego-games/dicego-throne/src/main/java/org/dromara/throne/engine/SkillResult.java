package org.dromara.throne.engine;

import java.util.List;

/**
 * 技能结算结果。damage 为对主目标造成的伤害（已含升级、虚弱、翻倍，未扣防御）；
 * baseDamage 为「按主目标是否虚弱减半之前」的伤害，供群体技能对其他目标各自计算虚弱。
 */
public record SkillResult(
    String skillId,
    String skillName,
    String sourceId,
    String targetId,
    int damage,
    int baseDamage,
    int healing,
    boolean attack,
    boolean unblockable,
    List<String> effects,
    List<TokenDelta> tokenChanges,
    BonusRollResult extraRoll
) {
    public SkillResult {
        effects = List.copyOf(effects);
        tokenChanges = List.copyOf(tokenChanges);
    }
}
