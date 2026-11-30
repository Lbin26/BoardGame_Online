package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.PatternType;

import java.util.Map;

/** 技能发动所需的骰型条件。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DicePattern(
    PatternType type,
    String faceName,
    Integer min,
    Map<String, Integer> faces,
    Integer length
) {
}
