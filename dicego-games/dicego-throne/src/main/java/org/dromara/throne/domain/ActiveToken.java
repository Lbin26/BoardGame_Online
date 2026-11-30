package org.dromara.throne.domain;

import org.dromara.throne.enums.TokenType;

/** 玩家身上的指示物实例。 */
public record ActiveToken(TokenType type, int stacks) {
}
