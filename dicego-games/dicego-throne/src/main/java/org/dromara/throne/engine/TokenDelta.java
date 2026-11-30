package org.dromara.throne.engine;

import org.dromara.throne.enums.TokenType;

/** 指示物变化记录：target 为 "self" 或具体玩家 id。 */
public record TokenDelta(String target, TokenType token, int stacks) {
}
