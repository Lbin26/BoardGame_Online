package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 按指定骰面数量计算的伤害。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DamagePerFace(int base, String faceName, int perFace) {
}
