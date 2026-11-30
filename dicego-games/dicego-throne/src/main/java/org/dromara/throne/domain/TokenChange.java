package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.TokenType;

/**
 * 指示物变化。stacks = 0 且 dynamicFace 非空时，层数由动态骰面数 × perFace 推导，
 * 这样「铁壁面数量」「火魂×2」都不用在结算器里按技能 id 写死。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TokenChange(
    TokenType tokenType,
    int stacks,
    String dynamicFace,
    int perFace
) {
}
