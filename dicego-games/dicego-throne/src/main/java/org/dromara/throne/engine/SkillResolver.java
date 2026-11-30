package org.dromara.throne.engine;

import org.dromara.throne.domain.BonusRoll;
import org.dromara.throne.domain.ConsumeTokenDamage;
import org.dromara.throne.domain.ConditionalToken;
import org.dromara.throne.domain.DiceFace;
import org.dromara.throne.domain.HeroDefinition;
import org.dromara.throne.domain.SkillDefinition;
import org.dromara.throne.domain.SkillOptions;
import org.dromara.throne.domain.SkillPreview;
import org.dromara.throne.domain.TokenDef;
import org.dromara.throne.domain.ThronePlayer;
import org.dromara.throne.domain.TokenChange;
import org.dromara.throne.enums.EffectTarget;
import org.dromara.throne.enums.SkillEffectType;
import org.dromara.throne.enums.TokenType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 技能结算。相对源项目的收敛：
 *  - 升级加成 / 附投骰 / 条件指示物 / 消耗换伤害全部配置驱动，无 switch(skill.id)；
 *  - 虚弱减半只在这里做一次，房间层不再重复减半；
 *  - 「不可防御」按配置跳过防御骰。
 */
public class SkillResolver {
    private final Random random;
    private final DiceEngine diceEngine;

    public SkillResolver(Random random, DiceEngine diceEngine) {
        this.random = random;
        this.diceEngine = diceEngine;
    }

    /**
     * 是否群体技能。以配置中的 effects 为准（燃烧之灵声明 aoe / allOpponents），
     * 不再像源项目那样声明了却从未在引擎里读取。
     */
    public static boolean isAreaAttack(SkillDefinition skill) {
        return skill.effects().stream().anyMatch(effect ->
            effect.type() == SkillEffectType.AOE || effect.target() == EffectTarget.ALL_OPPONENTS);
    }

    /** 旧调用入口：默认启用全部可选指示物效果。 */
    public SkillResult resolve(
        SkillDefinition skill,
        ThronePlayer source,
        ThronePlayer target,
        HeroDefinition hero,
        PatternMatch match,
        boolean upgraded
    ) {
        return resolve(skill, source, target, hero, match, upgraded, SkillOptions.ALL);
    }

    public SkillResult resolve(
        SkillDefinition skill,
        ThronePlayer source,
        ThronePlayer target,
        HeroDefinition hero,
        PatternMatch match,
        boolean upgraded,
        SkillOptions options
    ) {
        List<String> effects = new ArrayList<>();
        List<TokenDelta> deltas = new ArrayList<>();
        Map<String, Integer> counts = match.faceCounts();
        boolean unblockable = false;

        int baseDamage = 0;
        ConsumeTokenDamage consume = skill.consumeTokenDamage();
        if (consume != null && options.consumeToken()) {
            int consumed = Math.min(source.getTokenStacks(consume.tokenType()), consume.maxConsume());
            baseDamage = consumed * consume.perStack();
            source.removeToken(consume.tokenType(), consumed);
            unblockable = consume.unblockable();
            effects.add("移除" + consumed + "个" + consume.tokenType().label() + "，造成" + baseDamage + "点伤害"
                + (unblockable ? "（不可防御）" : ""));
            deltas.add(new TokenDelta("self", consume.tokenType(), -consumed));
        } else if (skill.damagePerFace() != null) {
            var perFace = skill.damagePerFace();
            baseDamage = perFace.base() + counts.getOrDefault(perFace.faceName(), 0) * perFace.perFace();
        } else if (skill.flatDamage() != null) {
            baseDamage = skill.flatDamage();
        }

        if (upgraded) {
            int bonus = 0;
            if (skill.upgradeBonusFace() != null) {
                bonus += counts.getOrDefault(skill.upgradeBonusFace(), 0);
            }
            bonus += skill.upgradeFlatBonus();
            if (bonus > 0) {
                baseDamage += bonus;
                effects.add("升级加成: +" + bonus + "伤害");
            }
        }

        int finalDamage = baseDamage;
        // 群体技能用：不按主目标虚弱减半的伤害基准，其他目标各自再判断是否虚弱。
        int aoeDamage = baseDamage;
        if (target.hasToken(TokenType.WEAKNESS)) {
            finalDamage = (int) Math.floor(finalDamage / 2.0);
            effects.add("目标处于虚弱状态，伤害减半为" + finalDamage);
        }
        if (skill.doubleIfAttackedByTarget() && source.wasAttackedByAny()) {
            finalDamage *= 2;
            aoeDamage *= 2;
            effects.add("本回合被对手攻击过，伤害翻倍为" + finalDamage);
        }

        BonusRollResult extraRoll = null;
        if (!skill.bonusRolls().isEmpty()) {
            int value = random.nextInt(6) + 1;
            BonusRoll hit = skill.bonusRolls().stream()
                .filter(b -> b.value() == value)
                .findFirst()
                .orElse(null);
            String face = faceName(hero, value);
            String effect = hit == null ? "无效果" : hit.description();
            if (hit != null) {
                finalDamage += hit.damageBonus();
                aoeDamage += hit.damageBonus();
                if (hit.tokenType() != null && hit.stacks() != 0) {
                    applyToken(hit.tokenType(), hit.stacks(), hit.target(), hero, source, target, deltas);
                }
            }
            extraRoll = new BonusRollResult(value, face, effect);
            effects.add("附投骰 " + value + "(" + face + "): " + effect);
        }

        ConditionalToken conditional = skill.conditionalToken();
        if (conditional != null && options.conditionalToken()
            && counts.getOrDefault(conditional.triggerFace(), 0) > 0) {
            applyToken(conditional.tokenType(), conditional.stacks(), conditional.target(),
                hero, source, target, deltas);
            effects.add(conditional.triggerFace() + "触发" + conditional.tokenType().label());
        }

        for (TokenChange change : skill.selfTokens()) {
            int stacks = dynamicStacks(change, counts);
            applyToken(change.tokenType(), stacks, EffectTarget.SELF, hero, source, target, deltas);
        }
        for (TokenChange change : skill.targetTokens()) {
            int stacks = dynamicStacks(change, counts);
            applyToken(change.tokenType(), stacks, EffectTarget.TARGET, hero, source, target, deltas);
        }

        int healing = 0;
        if (skill.healPerFace() != null) {
            var heal = skill.healPerFace();
            healing = counts.getOrDefault(heal.faceName(), 0) * heal.perFace();
            if (upgraded) {
                healing += heal.upgradeBonus();
                if (heal.upgradeBonus() > 0) {
                    effects.add("强化治疗: +" + heal.upgradeBonus());
                }
            }
            source.heal(healing);
            if (healing > 0) {
                effects.add("回复" + healing + "点HP");
            }
        }

        return new SkillResult(skill.id(), skill.name(), source.id(), target.id(), finalDamage, aoeDamage, healing,
            skill.attack(), unblockable, effects, deltas, extraRoll);
    }

    /**
     * 释放前预估：不修改任何玩家状态，防御掷骰/附投骰只给区间。
     * 可选指示物的开关由 {@link SkillOptions} 决定，前端据此展示勾选框与确认文案。
     */
    public SkillPreview preview(
        SkillDefinition skill,
        ThronePlayer source,
        ThronePlayer target,
        HeroDefinition hero,
        PatternMatch match,
        boolean upgraded,
        SkillOptions options
    ) {
        Map<String, Integer> counts = match.faceCounts();
        List<SkillPreview.TokenEffect> tokens = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        int damage = 0;

        ConsumeTokenDamage consume = skill.consumeTokenDamage();
        if (consume != null) {
            int available = source.getTokenStacks(consume.tokenType());
            int consumed = Math.min(available, consume.maxConsume());
            boolean applied = options.consumeToken() && consumed > 0;
            if (applied) {
                damage = consumed * consume.perStack();
            }
            tokens.add(new SkillPreview.TokenEffect(
                "consume", consume.tokenType().name(), consume.tokenType().label(),
                tokenDescription(hero, consume.tokenType()), true, applied, consumed,
                applied
                    ? "消耗 " + consumed + " 层，造成 " + damage + " 点" + (consume.unblockable() ? "不可防御" : "") + "伤害"
                    : "已关闭，不消耗指示物"));
        } else if (skill.damagePerFace() != null) {
            var perFace = skill.damagePerFace();
            damage = perFace.base() + counts.getOrDefault(perFace.faceName(), 0) * perFace.perFace();
        } else if (skill.flatDamage() != null) {
            damage = skill.flatDamage();
        }

        if (upgraded) {
            int bonus = 0;
            if (skill.upgradeBonusFace() != null) {
                bonus += counts.getOrDefault(skill.upgradeBonusFace(), 0);
            }
            bonus += skill.upgradeFlatBonus();
            damage += bonus;
            if (bonus > 0) {
                notes.add("升级加成 +" + bonus + " 伤害");
            }
        }

        if (target.hasToken(TokenType.WEAKNESS)) {
            damage = (int) Math.floor(damage / 2.0);
            tokens.add(new SkillPreview.TokenEffect(
                "target:WEAKNESS", TokenType.WEAKNESS.name(), TokenType.WEAKNESS.label(),
                tokenDescription(hero, TokenType.WEAKNESS), false, true,
                target.getTokenStacks(TokenType.WEAKNESS), "目标虚弱，伤害减半"));
        }
        if (skill.doubleIfAttackedByTarget() && source.wasAttackedByAny()) {
            damage *= 2;
            notes.add("本回合被目标攻击过，伤害翻倍");
        }

        int armorBreak = target.getTokenStacks(TokenType.ARMOR_BREAK);
        if (armorBreak > 0) {
            damage += armorBreak * 2;
            tokens.add(new SkillPreview.TokenEffect(
                "target:ARMOR_BREAK", TokenType.ARMOR_BREAK.name(), TokenType.ARMOR_BREAK.label(),
                tokenDescription(hero, TokenType.ARMOR_BREAK), false, true,
                armorBreak, "破甲额外造成 " + (armorBreak * 2) + " 点伤害"));
        }

        int bonusMin = 0;
        int bonusMax = 0;
        if (!skill.bonusRolls().isEmpty()) {
            bonusMin = skill.bonusRolls().stream().mapToInt(BonusRoll::damageBonus).min().orElse(0);
            bonusMax = skill.bonusRolls().stream().mapToInt(BonusRoll::damageBonus).max().orElse(0);
            notes.add("附投骰随机追加 " + bonusMin + "~" + bonusMax + " 伤害，并可能触发额外指示物");
        }

        ConditionalToken conditional = skill.conditionalToken();
        if (conditional != null && counts.getOrDefault(conditional.triggerFace(), 0) > 0) {
            boolean applied = options.conditionalToken();
            tokens.add(new SkillPreview.TokenEffect(
                "conditional", conditional.tokenType().name(), conditional.tokenType().label(),
                tokenDescription(hero, conditional.tokenType()), true, applied,
                conditional.stacks(),
                applied
                    ? conditional.triggerFace() + " 触发：" + (conditional.target() == EffectTarget.SELF ? "自身" : "目标")
                        + "获得 " + conditional.stacks() + " 层"
                    : "已关闭，不触发条件指示物"));
        }

        addFixedTokenPreviews(skill.selfTokens(), "self", "自身", hero, counts, tokens);
        addFixedTokenPreviews(skill.targetTokens(), "target", "目标", hero, counts, tokens);

        int healing = 0;
        if (skill.healPerFace() != null) {
            var heal = skill.healPerFace();
            healing = counts.getOrDefault(heal.faceName(), 0) * heal.perFace();
            if (upgraded) healing += heal.upgradeBonus();
        }

        return new SkillPreview(skill.id(), skill.name(),
            damage + bonusMin, damage + bonusMax, healing, tokens, notes);
    }

    private void addFixedTokenPreviews(
        List<TokenChange> changes,
        String keyPrefix,
        String ownerLabel,
        HeroDefinition hero,
        Map<String, Integer> counts,
        List<SkillPreview.TokenEffect> tokens
    ) {
        for (TokenChange change : changes) {
            int stacks = dynamicStacks(change, counts);
            if (stacks == 0) continue;
            tokens.add(new SkillPreview.TokenEffect(
                keyPrefix + ":" + change.tokenType().name(), change.tokenType().name(),
                change.tokenType().label(), tokenDescription(hero, change.tokenType()),
                false, true, stacks,
                ownerLabel + (stacks > 0 ? "获得 " : "移除 ") + Math.abs(stacks) + " 层"));
        }
    }

    private String tokenDescription(HeroDefinition hero, TokenType type) {
        return hero.tokens().stream()
            .filter(t -> t.type() == type)
            .map(TokenDef::description)
            .findFirst()
            .orElse(type.label());
    }

    /** 火法护盾不格挡而是反击 / 获得专精；铁卫按 4+ 格挡，铁壁层数增加骰数。 */
    public DefenseResult resolveDefense(
        ThronePlayer defender,
        int damage,
        ThronePlayer attacker,
        HeroDefinition hero
    ) {
        var defense = hero.defenseSkill();
        if (defense == null) {
            return new DefenseResult(0, List.of());
        }

        if ("FIRE_SHIELD".equals(defense.mode())) {
            List<Integer> rolls = diceEngine.roll(defense.baseDice());
            List<String> faces = diceEngine.translateFaces(rolls, hero);
            long counter = faces.stream().filter(defense.counterFace()::equals).count();
            long mastery = faces.stream().filter(defense.masteryFace()::equals).count();
            List<String> effects = new ArrayList<>();
            effects.add("火焰护盾: 投出 [" + String.join(", ", faces) + "]");
            if (counter > 0 && attacker != null) {
                attacker.takeDamage((int) counter);
                effects.add("火焰护盾反击: 造成" + counter + "点不可防御伤害");
            }
            if (mastery > 0 && defense.masteryToken() != null) {
                defender.addToken(defense.masteryToken(), (int) mastery, hero.maxStacks(defense.masteryToken()));
                effects.add("火焰护盾: 获得" + mastery + "个" + defense.masteryToken().label());
            }
            return new DefenseResult(0, effects);
        }

        int ironWall = defender.getTokenStacks(TokenType.IRON_WALL);
        int diceCount = defense.baseDice() + ironWall;
        long blocked = diceEngine.roll(diceCount).stream().filter(v -> v >= 4).count();
        if (ironWall > 0) {
            defender.removeToken(TokenType.IRON_WALL, 1);
        }
        return new DefenseResult(Math.min((int) blocked, damage), List.of());
    }

    private int dynamicStacks(TokenChange change, Map<String, Integer> counts) {
        if (change.stacks() != 0 || change.dynamicFace() == null) {
            return change.stacks();
        }
        return counts.getOrDefault(change.dynamicFace(), 0) * change.perFace();
    }

    private void applyToken(
        TokenType type,
        int stacks,
        EffectTarget target,
        HeroDefinition hero,
        ThronePlayer source,
        ThronePlayer targetPlayer,
        List<TokenDelta> deltas
    ) {
        if (type == null || stacks == 0) {
            return;
        }
        ThronePlayer owner = target == EffectTarget.SELF ? source : targetPlayer;
        if (owner == null) {
            return;
        }
        // 嘲讽必须记住施加者，多人局才能约束下回合的攻击目标。
        if (type == TokenType.TAUNT && stacks > 0 && owner != source) {
            owner.setTauntSourceId(source.id());
        }
        String label = target == EffectTarget.SELF ? "self" : owner.id();
        if (stacks > 0) {
            owner.addToken(type, stacks, hero.maxStacks(type));
            deltas.add(new TokenDelta(label, type, stacks));
        } else {
            owner.removeToken(type, -stacks);
            deltas.add(new TokenDelta(label, type, stacks));
        }
    }

    private String faceName(HeroDefinition hero, int value) {
        return hero.diceFaces().stream()
            .filter(f -> f.value() == value)
            .map(DiceFace::name)
            .findFirst()
            .orElse("未知");
    }
}
