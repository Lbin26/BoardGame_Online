package org.dromara.throne.engine;

import org.dromara.throne.config.HeroRegistry;
import org.dromara.throne.domain.HeroDefinition;
import org.dromara.throne.domain.SkillDefinition;
import org.dromara.throne.domain.SkillOptions;
import org.dromara.throne.domain.SkillPreview;
import org.dromara.throne.domain.ThronePlayer;
import org.dromara.throne.enums.TokenType;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SkillResolverTest {
    private final HeroDefinition fire = HeroRegistry.fireMage();
    private final HeroDefinition iron = HeroRegistry.ironSentinel();

    private static Random fixedFace(int face) {
        return new Random() {
            @Override
            public int nextInt(int bound) {
                return bound == 6 ? face - 1 : super.nextInt(bound);
            }
        };
    }

    private SkillResolver resolverForFace(int face) {
        Random random = fixedFace(face);
        return new SkillResolver(random, new DiceEngine(random));
    }

    private PatternMatch match(Map<String, Integer> counts) {
        return new PatternMatch(true, 0, counts);
    }

    private ThronePlayer player(String id, HeroDefinition hero) {
        ThronePlayer player = new ThronePlayer(id, id);
        player.setHero(hero.id(), hero.maxHp());
        return player;
    }

    @Test
    void fireballScalesWithFireFacesAndUpgrade() {
        SkillDefinition skill = fire.skill("fireball");
        PatternMatch counts = match(Map.of("火焰", 3, "燃烧", 1, "火魂", 1));

        ThronePlayer source = player("s", fire);
        SkillResult base = resolverForFace(1).resolve(skill, source, player("t", iron), fire, counts, false);
        assertEquals(6, base.damage());
        assertEquals(1, source.getTokenStacks(TokenType.FIRE_MASTERY));

        ThronePlayer upgraded = player("s2", fire);
        SkillResult result = resolverForFace(1).resolve(skill, upgraded, player("t2", iron), fire, counts, true);
        assertEquals(9, result.damage());
        assertTrue(result.effects().stream().anyMatch(e -> e.contains("升级加成")));
    }

    @Test
    void weaknessHalvesDamageOnlyOnce() {
        ThronePlayer target = player("t", iron);
        target.addToken(TokenType.WEAKNESS, 1, 1);
        SkillResult result = resolverForFace(1).resolve(fire.skill("fireball"), player("s", fire), target, fire,
            match(Map.of("火焰", 3)), false);
        assertEquals(3, result.damage());
        assertEquals(1, result.effects().stream().filter(e -> e.contains("伤害减半")).count());
    }

    @Test
    void burnOutConsumesMasteryAndSkipsDefense() {
        ThronePlayer source = player("s", fire);
        source.addToken(TokenType.FIRE_MASTERY, 5, 5);
        SkillResult result = resolverForFace(1).resolve(fire.skill("burn-out"), source,
            player("t", iron), fire, match(Map.of("火焰", 1, "燃烧", 1, "火魂", 1, "流星", 1)), false);

        assertEquals(12, result.damage());
        assertTrue(result.unblockable());
        assertEquals(2, source.getTokenStacks(TokenType.FIRE_MASTERY), "消耗4层后升级卡再返还1层");
        assertTrue(result.tokenChanges().stream()
            .anyMatch(d -> d.token() == TokenType.FIRE_MASTERY && d.stacks() == -4));
    }

    @Test
    void vengeanceDoublesWhenAttackedByAnyOpponent() {
        SkillDefinition skill = iron.skill("vengeance");
        ThronePlayer source = player("s", iron);
        // 多人局：攻击者不一定是本次技能的目标，仍应触发翻倍。
        source.markAttackedBy("third");
        SkillResult doubled = resolverForFace(1).resolve(skill, source, player("t", fire), iron,
            match(Map.of("复仇", 1)), false);
        assertEquals(8, doubled.damage());

        SkillResult normal = resolverForFace(1).resolve(skill, player("s2", iron), player("t2", fire), iron,
            match(Map.of("复仇", 1)), false);
        assertEquals(4, normal.damage());
    }

    @Test
    void fortressHealsFromIronWallFaces() {
        ThronePlayer source = player("s", iron);
        source.takeDamage(30);
        SkillResult base = resolverForFace(1).resolve(iron.skill("fortress"), source,
            player("t", fire), iron, match(Map.of("铁壁", 3, "盾击", 2)), false);
        assertEquals(6, base.healing());
        assertEquals(26, source.hp());
        assertEquals(3, source.getTokenStacks(TokenType.IRON_WALL));

        ThronePlayer upgraded = player("s2", iron);
        upgraded.takeDamage(30);
        SkillResult result = resolverForFace(1).resolve(iron.skill("fortress"), upgraded,
            player("t2", fire), iron, match(Map.of("铁壁", 3)), true);
        assertEquals(8, result.healing());
        assertEquals(28, upgraded.hp());
    }

    @Test
    void flameBurstBonusRollIsConfigDriven() {
        SkillDefinition skill = fire.skill("flame-burst");
        Map<String, Integer> counts = match(Map.of("火焰", 3, "流星", 1)).faceCounts();

        SkillResult fireFace = resolverForFace(1).resolve(skill, player("s", fire),
            player("t", iron), fire, match(counts), false);
        assertEquals(9, fireFace.damage());
        assertEquals(1, fireFace.extraRoll().value());
        assertEquals("火焰", fireFace.extraRoll().face());

        ThronePlayer target = player("t2", iron);
        SkillResult burn = resolverForFace(4).resolve(skill, player("s2", fire), target, fire, match(counts), false);
        assertEquals(6, burn.damage());
        assertEquals(1, target.getTokenStacks(TokenType.BURN));

        ThronePlayer source = player("s3", fire);
        resolverForFace(5).resolve(skill, source, player("t3", iron), fire, match(counts), false);
        assertEquals(2, source.getTokenStacks(TokenType.FIRE_MASTERY));

        ThronePlayer knocked = player("t4", iron);
        resolverForFace(6).resolve(skill, player("s4", fire), knocked, fire, match(counts), false);
        assertEquals(1, knocked.getTokenStacks(TokenType.KNOCKDOWN));
    }

    @Test
    void heavySlashAppliesArmorBreakWhenShieldFacePresent() {
        ThronePlayer target = player("t", fire);
        SkillResult result = resolverForFace(1).resolve(iron.skill("heavy-slash"), player("s", iron),
            target, iron, match(Map.of("重斩", 2, "盾击", 1)), false);
        assertEquals(6, result.damage());
        assertEquals(1, target.getTokenStacks(TokenType.ARMOR_BREAK));
        assertTrue(result.tokenChanges().stream().anyMatch(d -> d.token() == TokenType.ARMOR_BREAK));
    }

    @Test
    void fireShieldCountersInsteadOfBlocking() {
        ThronePlayer attacker = player("a", iron);
        SkillResult ignored = resolverForFace(1).resolve(fire.skill("flame-burst"), player("f", fire), attacker,
            fire, match(Map.of("火焰", 3, "流星", 1)), false);
        assertTrue(ignored.damage() >= 6);

        SkillResolver resolver = resolverForFace(1);
        DefenseResult defense = resolver.resolveDefense(player("d", fire), 10, attacker, fire);
        assertEquals(0, defense.blocked());
        assertEquals(4, 50 - attacker.hp(), "4 个火焰防御骰反伤 4 点");

        ThronePlayer defender = player("d2", fire);
        resolverForFace(6).resolveDefense(defender, 10, player("a2", iron), fire);
        assertEquals(4, defender.getTokenStacks(TokenType.FIRE_MASTERY));
    }

    @Test
    void blockDefenseUsesIronWallDiceAndConsumesOneStack() {
        ThronePlayer defender = player("d", iron);
        defender.addToken(TokenType.IRON_WALL, 2, 3);
        DefenseResult defense = resolverForFace(6).resolveDefense(defender, 2, player("a", fire), iron);
        assertEquals(2, defense.blocked(), "格挡不超过本次伤害");
        assertEquals(1, defender.getTokenStacks(TokenType.IRON_WALL));
    }

    @Test
    void previewShowsDamageAndAppliedTokenEffects() {
        ThronePlayer source = player("s", fire);
        source.addToken(TokenType.FIRE_MASTERY, 4, 5);
        ThronePlayer target = player("t", iron);
        SkillDefinition skill = fire.skill("burn-out");
        var counts = match(Map.of("火焰", 1, "燃烧", 1, "火魂", 1, "流星", 1));

        SkillPreview preview = resolverForFace(1).preview(skill, source, target, fire, counts, false, SkillOptions.ALL);
        assertEquals(12, preview.damageMin());
        assertEquals(12, preview.damageMax());
        assertTrue(preview.tokens().stream().anyMatch(t -> t.optional() && t.applied()
            && t.type().equals("FIRE_MASTERY") && t.name().equals("火焰专精")));
        assertEquals(4, source.getTokenStacks(TokenType.FIRE_MASTERY), "预估不能消耗真实层数");
    }

    @Test
    void disabledOptionalTokensChangeBothPreviewAndResolution() {
        ThronePlayer source = player("s", fire);
        source.addToken(TokenType.FIRE_MASTERY, 4, 5);
        SkillDefinition burnOut = fire.skill("burn-out");
        var counts = match(Map.of("火焰", 1, "燃烧", 1, "火魂", 1, "流星", 1));
        SkillOptions disabled = new SkillOptions(false, false);

        SkillPreview preview = resolverForFace(1).preview(burnOut, source, player("t", iron), fire,
            counts, false, disabled);
        assertEquals(0, preview.damageMin());
        assertTrue(preview.tokens().stream().anyMatch(t -> t.optional() && !t.applied()));

        SkillResult result = resolverForFace(1).resolve(burnOut, source, player("t2", iron), fire,
            counts, false, disabled);
        assertEquals(5, source.getTokenStacks(TokenType.FIRE_MASTERY), "关闭消耗后不扣除专精，仅按技能定义返还 1 层");
        assertEquals(0, result.damage(), "关闭消耗后不再由专精换伤害");
    }

    @Test
    void conditionalTokenCanBeSkipped() {
        SkillDefinition skill = iron.skill("heavy-slash");
        var counts = match(Map.of("重斩", 2, "盾击", 1));
        ThronePlayer target = player("t", fire);

        SkillResult result = resolverForFace(1).resolve(skill, player("s", iron), target, iron,
            counts, false, new SkillOptions(true, false));
        assertEquals(0, target.getTokenStacks(TokenType.ARMOR_BREAK));
        SkillPreview preview = resolverForFace(1).preview(skill, player("s2", iron), target, iron,
            counts, false, new SkillOptions(true, false));
        assertTrue(preview.tokens().stream().anyMatch(t -> t.optional() && !t.applied()));
    }
}
