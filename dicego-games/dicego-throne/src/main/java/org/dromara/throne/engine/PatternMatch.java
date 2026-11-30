package org.dromara.throne.engine;

import java.util.Map;

/** 骰型匹配结果。extraFaces 用于「每个额外面加伤」类技能。 */
public record PatternMatch(boolean matched, int extraFaces, Map<String, Integer> faceCounts) {
    public static PatternMatch noMatch(Map<String, Integer> faceCounts) {
        return new PatternMatch(false, 0, faceCounts);
    }
}
