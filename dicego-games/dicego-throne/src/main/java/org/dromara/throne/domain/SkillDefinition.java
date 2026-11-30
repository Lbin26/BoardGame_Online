package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * 技能定义。源项目在 SkillResolver 里按 skill.id 写了多处 switch，这里全部改成数据字段：
 * flatDamage / damagePerFace / consumeTokenDamage / upgradeBonusFace / upgradeFlatBonus /
 * upgradeHealBonus / bonusRolls / conditionalToken / healPerFace。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SkillDefinition(
    String id,
    String name,
    String description,
    DicePattern requiredPattern,
    Integer flatDamage,
    DamagePerFace damagePerFace,
    boolean attack,
    List<SkillEffect> effects,
    List<TokenChange> selfTokens,
    List<TokenChange> targetTokens,
    String upgradeBonusFace,
    int upgradeFlatBonus,
    int upgradeHealBonus,
    boolean doubleIfAttackedByTarget,
    List<BonusRoll> bonusRolls,
    ConditionalToken conditionalToken,
    HealPerFace healPerFace,
    ConsumeTokenDamage consumeTokenDamage
) {
    public List<SkillEffect> effects() {
        return effects == null ? List.of() : effects;
    }

    public List<TokenChange> selfTokens() {
        return selfTokens == null ? List.of() : selfTokens;
    }

    public List<TokenChange> targetTokens() {
        return targetTokens == null ? List.of() : targetTokens;
    }

    public List<BonusRoll> bonusRolls() {
        return bonusRolls == null ? List.of() : bonusRolls;
    }
}
