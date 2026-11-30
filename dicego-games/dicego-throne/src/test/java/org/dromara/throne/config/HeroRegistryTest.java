package org.dromara.throne.config;

import org.dromara.throne.domain.HeroDefinition;
import org.dromara.throne.domain.SkillDefinition;
import org.dromara.throne.enums.TokenType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 验证 JSON 英雄配置能被正确反序列化，关键数值不在 Java 里硬编码。 */
class HeroRegistryTest {

    @Test
    void loadsBothHeroesWithFullData() {
        assertEquals(2, HeroRegistry.all().size());
        HeroDefinition fire = HeroRegistry.fireMage();
        HeroDefinition iron = HeroRegistry.ironSentinel();

        assertEquals("火法", fire.name());
        assertEquals(50, fire.maxHp());
        assertEquals(6, fire.diceFaces().size());
        assertEquals(4, fire.skills().size());
        assertEquals(15, fire.cardDeck().size());
        assertEquals(4, fire.tokens().size());
        assertEquals(4, fire.defenseSkill().baseDice());

        assertEquals("铁卫", iron.name());
        assertEquals(4, iron.skills().size());
        assertEquals(15, iron.cardDeck().size());
        assertEquals(2, iron.defenseSkill().baseDice());
    }

    @Test
    void specialRulesAreDataDriven() {
        SkillDefinition burnOut = HeroRegistry.fireMage().skill("burn-out");
        assertNotNull(burnOut);
        assertNotNull(burnOut.consumeTokenDamage());
        assertEquals(TokenType.FIRE_MASTERY, burnOut.consumeTokenDamage().tokenType());
        assertEquals(4, burnOut.consumeTokenDamage().maxConsume());
        assertEquals(3, burnOut.consumeTokenDamage().perStack());
        assertTrue(burnOut.consumeTokenDamage().unblockable());

        SkillDefinition flameBurst = HeroRegistry.fireMage().skill("flame-burst");
        assertEquals(6, flameBurst.bonusRolls().size());
        assertEquals(2, flameBurst.upgradeFlatBonus());

        SkillDefinition vengeance = HeroRegistry.ironSentinel().skill("vengeance");
        assertTrue(vengeance.doubleIfAttackedByTarget());
        assertEquals(TokenType.TAUNT, vengeance.targetTokens().get(0).tokenType());

        SkillDefinition fortress = HeroRegistry.ironSentinel().skill("fortress");
        assertEquals(2, fortress.healPerFace().perFace());
        assertEquals(2, fortress.healPerFace().upgradeBonus());
        assertEquals("铁壁", fortress.selfTokens().get(0).dynamicFace());
    }

    @Test
    void fireShieldModeIsConfigured() {
        assertEquals("FIRE_SHIELD", HeroRegistry.fireMage().defenseSkill().mode());
        assertEquals("火焰", HeroRegistry.fireMage().defenseSkill().counterFace());
        assertEquals("流星", HeroRegistry.fireMage().defenseSkill().masteryFace());
        assertEquals("BLOCK", HeroRegistry.ironSentinel().defenseSkill().mode());
    }
}
