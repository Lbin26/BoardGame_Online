package org.dromara.throne.engine;

import org.dromara.throne.domain.CardDef;
import org.dromara.throne.domain.CardEffectDef;
import org.dromara.throne.domain.CardInstance;
import org.dromara.throne.domain.HeroDefinition;
import org.dromara.throne.domain.ThronePlayer;
import org.dromara.throne.enums.CardEffectType;
import org.dromara.throne.enums.CardType;
import org.dromara.throne.enums.EffectTarget;
import org.dromara.throne.enums.TokenType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 卡牌实例与效果结算。失败时 CP 和手牌都不变。 */
public class CardManager {

    public List<CardInstance> createDeck(HeroDefinition hero) {
        return hero.cardDeck().stream().map(this::instantiate).toList();
    }

    private CardInstance instantiate(CardDef def) {
        return new CardInstance(
            UUID.randomUUID().toString(),
            def.id(),
            def.name(),
            def.type(),
            def.cpCost(),
            def.description(),
            List.copyOf(def.effects()),
            def.upgradeTarget()
        );
    }

    public CardUseResult useActionCard(
        CardInstance card,
        ThronePlayer source,
        ThronePlayer target,
        HeroDefinition hero
    ) {
        if (!source.spendCP(card.cpCost())) {
            return CardUseResult.fail("CP不足，需要" + card.cpCost() + "点CP");
        }
        source.removeFromHand(card.id());
        source.discardPile().add(card);

        List<String> effects = new ArrayList<>();
        effects.add("使用【" + card.name() + "】，消耗" + card.cpCost() + "CP");
        for (CardEffectDef effect : card.effects()) {
            applyEffect(effect, source, target, hero, effects);
        }
        return new CardUseResult(true, "使用【" + card.name() + "】", effects);
    }

    public CardUseResult useUpgradeCard(CardInstance card, ThronePlayer source) {
        if (!source.spendCP(card.cpCost())) {
            return CardUseResult.fail("CP不足，需要" + card.cpCost() + "点CP");
        }
        source.removeFromHand(card.id());
        source.discardPile().add(card);
        List<String> effects = new ArrayList<>();
        if (card.upgradeTarget() != null) {
            source.addUpgrade(card.upgradeTarget());
            effects.add("升级技能: " + card.upgradeTarget());
        }
        return new CardUseResult(true, "使用升级卡【" + card.name() + "】", effects);
    }

    /** 升级卡与行动卡的分派由房间层做，避免卡牌管理器自己判断玩家手牌归属。 */
    public CardUseResult use(CardInstance card, ThronePlayer source, ThronePlayer target, HeroDefinition hero) {
        return card.type() == CardType.UPGRADE
            ? useUpgradeCard(card, source)
            : useActionCard(card, source, target, hero);
    }

    private void applyEffect(
        CardEffectDef effect,
        ThronePlayer source,
        ThronePlayer target,
        HeroDefinition hero,
        List<String> effects
    ) {
        int value = effect.value() == null ? 1 : effect.value();
        switch (effect.type()) {
            case DAMAGE -> {
                if (target != null && value > 0) {
                    int damage = value;
                    if (target.hasToken(TokenType.WEAKNESS)) {
                        damage = (int) Math.floor(damage / 2.0);
                        effects.add("目标处于虚弱，伤害减半");
                    }
                    target.takeDamage(damage);
                    effects.add("造成" + damage + "点伤害");
                }
            }
            case HEAL -> effects.add("回复" + source.heal(value) + "点HP");
            case DRAW -> {
                int drawn = 0;
                for (int i = 0; i < value; i++) {
                    if (source.drawCard() == null) {
                        effects.add("牌库已空");
                        break;
                    }
                    drawn++;
                }
                effects.add("抽" + drawn + "张牌");
            }
            case CP_GAIN -> {
                source.gainCP(value);
                effects.add("获得" + value + "点CP");
            }
            case APPLY_TOKEN -> {
                if (effect.tokenType() != null) {
                    ThronePlayer owner = effect.target() == EffectTarget.SELF ? source : target;
                    if (owner != null) {
                        owner.addToken(effect.tokenType(), value, hero.maxStacks(effect.tokenType()));
                        if (effect.tokenType() == TokenType.TAUNT && owner != source && value > 0) {
                            owner.setTauntSourceId(source.id());
                        }
                        effects.add("对" + (owner == source ? "自己" : "对手") + "施加" + value + "层"
                            + effect.tokenType().label());
                    }
                }
            }
            case REMOVE_TOKEN -> {
                if (effect.tokenType() != null) {
                    source.removeToken(effect.tokenType(), 1);
                    effects.add("移除" + effect.tokenType().label());
                }
            }
            case MODIFY_SKILL -> effects.add("技能升级卡");
        }
    }
}
