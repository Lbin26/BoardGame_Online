package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.TokenType;

import java.util.List;

/** 英雄定义，从 resources/throne/heroes/*.json 反序列化。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record HeroDefinition(
    String id,
    String name,
    String description,
    int maxHp,
    List<DiceFace> diceFaces,
    List<SkillDefinition> skills,
    DefenseSkill defenseSkill,
    List<TokenDef> tokens,
    List<CardDef> cardDeck
) {
    public List<DiceFace> diceFaces() {
        return diceFaces == null ? List.of() : diceFaces;
    }

    public List<SkillDefinition> skills() {
        return skills == null ? List.of() : skills;
    }

    public List<TokenDef> tokens() {
        return tokens == null ? List.of() : tokens;
    }

    public List<CardDef> cardDeck() {
        return cardDeck == null ? List.of() : cardDeck;
    }

    public int maxStacks(TokenType tokenType) {
        return tokens().stream()
            .filter(t -> t.type() == tokenType)
            .map(TokenDef::maxStacks)
            .findFirst()
            .orElse(5);
    }

    public SkillDefinition skill(String skillId) {
        return skills().stream().filter(s -> s.id().equals(skillId)).findFirst().orElse(null);
    }
}
