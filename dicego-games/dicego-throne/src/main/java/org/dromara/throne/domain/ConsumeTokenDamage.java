package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.TokenType;

/** 消耗自身指示物换伤害。unblockable=true 时跳过对方防御骰。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ConsumeTokenDamage(
    TokenType tokenType,
    int maxConsume,
    int perStack,
    boolean unblockable
) {
}
