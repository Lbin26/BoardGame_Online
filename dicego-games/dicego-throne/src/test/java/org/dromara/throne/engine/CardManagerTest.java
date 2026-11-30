package org.dromara.throne.engine;

import org.dromara.throne.config.HeroRegistry;
import org.dromara.throne.domain.CardInstance;
import org.dromara.throne.domain.HeroDefinition;
import org.dromara.throne.domain.ThronePlayer;
import org.dromara.throne.enums.TokenType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class CardManagerTest {
    private final CardManager manager = new CardManager();

    private ThronePlayer player(String heroId) {
        ThronePlayer player = new ThronePlayer("p", "玩家", new Random(1));
        HeroDefinition hero = HeroRegistry.get(heroId);
        player.setHero(hero.id(), hero.maxHp());
        return player;
    }

    private CardInstance card(String heroId, String defId) {
        return manager.createDeck(HeroRegistry.get(heroId)).stream()
            .filter(c -> c.defId().equals(defId))
            .findFirst()
            .orElseThrow();
    }

    @Test
    void damageCardHalvesAgainstWeakness() {
        ThronePlayer source = player("fire-mage");
        ThronePlayer target = player("iron-sentinel");
        target.addToken(TokenType.WEAKNESS, 1, 1);
        CardInstance inferno = card("fire-mage", "fm-inferno");
        source.hand().add(inferno);

        CardUseResult result = manager.useActionCard(inferno, source, target, HeroRegistry.fireMage());
        assertTrue(result.success());
        assertEquals(49, target.hp(), "3 点伤害被虚弱减半并向下取整");
        assertEquals(0, source.cp());
        assertTrue(source.hand().isEmpty());
        assertEquals(List.of(inferno), source.discardPile());
    }

    @Test
    void insufficientCpLeavesCardInHand() {
        ThronePlayer source = player("fire-mage");
        source.spendCP(2);
        CardInstance strike = card("fire-mage", "fm-flame-strike");
        source.hand().add(strike);

        CardUseResult result = manager.useActionCard(strike, source, player("iron-sentinel"),
            HeroRegistry.fireMage());
        assertFalse(result.success());
        assertTrue(result.message().contains("CP不足"));
        assertEquals(0, source.cp());
        assertEquals(List.of(strike), source.hand());
    }

    @Test
    void healAndCpGainApplyToSource() {
        ThronePlayer source = player("fire-mage");
        source.gainCP(3);
        source.takeDamage(10);
        CardInstance phoenix = card("fire-mage", "fm-phoenix");
        source.hand().add(phoenix);
        manager.useActionCard(phoenix, source, null, HeroRegistry.fireMage());
        assertEquals(45, source.hp());
        assertEquals(3, source.cp());

        CardInstance meditate = card("fire-mage", "fm-meditate");
        source.hand().add(meditate);
        CardUseResult result = manager.useActionCard(meditate, source, null, HeroRegistry.fireMage());
        assertTrue(result.success());
        assertEquals(4, source.cp());
    }

    @Test
    void drawCardReshufflesDiscardPile() {
        ThronePlayer source = player("fire-mage");
        HeroDefinition hero = HeroRegistry.fireMage();
        List<CardInstance> deck = manager.createDeck(hero);
        source.initDeck(deck.subList(0, 3), new Random(3));
        assertEquals(3, source.hand().size());
        source.discardPile().add(deck.get(3));

        CardInstance focus = card("fire-mage", "fm-focus");
        source.hand().add(focus);
        CardUseResult result = manager.useActionCard(focus, source, null, hero);
        assertTrue(result.success());
        assertTrue(result.effects().stream().noneMatch(e -> e.contains("牌库已空")));
        assertEquals(5, source.hand().size(), "抽 2 张，其中一张来自洗回的弃牌堆");
    }

    @Test
    void upgradeCardPermanentlyUnlocksSkillBonus() {
        ThronePlayer source = player("fire-mage");
        source.gainCP(3);
        CardInstance upgrade = card("fire-mage", "fm-upgrade-fireball");
        source.hand().add(upgrade);

        CardUseResult result = manager.useUpgradeCard(upgrade, source);
        assertTrue(result.success());
        assertEquals(2, source.cp());
        assertTrue(source.hasUpgrade("fireball"));
        assertEquals(List.of(upgrade), source.discardPile());
    }
}
