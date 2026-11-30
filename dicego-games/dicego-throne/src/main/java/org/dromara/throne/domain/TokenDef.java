package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.TokenType;

/** 指示物定义，maxStacks 决定叠加上限。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TokenDef(TokenType type, String name, int maxStacks, boolean debuff, String description) {
}
