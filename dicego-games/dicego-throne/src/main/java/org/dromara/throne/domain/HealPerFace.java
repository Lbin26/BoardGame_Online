package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 按骰面数量回复 HP，可配置升级额外治疗。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record HealPerFace(String faceName, int perFace, int upgradeBonus) {
}
