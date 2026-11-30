package org.dromara.throne.engine;

import org.dromara.throne.domain.DiceFace;
import org.dromara.throne.domain.DicePattern;
import org.dromara.throne.domain.HeroDefinition;
import org.dromara.throne.enums.PatternType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** 服务端权威骰子引擎。Random 注入，便于测试复现。 */
public class DiceEngine {
    private final Random random;

    public DiceEngine(Random random) {
        this.random = random;
    }

    public List<Integer> roll(int count) {
        List<Integer> values = new java.util.ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            values.add(random.nextInt(6) + 1);
        }
        return List.copyOf(values);
    }

    /** 数值译为骰面名。未配置的数值落为「未知」，与源项目一致。 */
    public List<String> translateFaces(List<Integer> values, HeroDefinition hero) {
        Map<Integer, String> faceMap = new LinkedHashMap<>();
        for (DiceFace face : hero.diceFaces()) {
            faceMap.put(face.value(), face.name());
        }
        return values.stream().map(v -> faceMap.getOrDefault(v, "未知")).toList();
    }

    public Map<String, Integer> countFaces(List<String> faces) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String face : faces) {
            counts.merge(face, 1, Integer::sum);
        }
        return counts;
    }

    /**
     * 骰型匹配。straight 沿用源项目语义：只需 N 种不同面，不要求连续数值。
     * extraFaces 为超出最低要求的面数。
     */
    public PatternMatch matchPattern(List<String> faces, DicePattern pattern) {
        Map<String, Integer> counts = countFaces(faces);
        if (pattern == null || pattern.type() == null) {
            return PatternMatch.noMatch(counts);
        }

        boolean matched = false;
        int extraFaces = 0;
        switch (pattern.type()) {
            case COUNT -> {
                int count = counts.getOrDefault(pattern.faceName(), 0);
                int min = pattern.min() == null ? 0 : pattern.min();
                matched = count >= min;
                extraFaces = Math.max(0, count - min);
            }
            case EXACT_SET -> {
                matched = true;
                if (pattern.faces() != null) {
                    for (Map.Entry<String, Integer> required : pattern.faces().entrySet()) {
                        if (counts.getOrDefault(required.getKey(), 0) < required.getValue()) {
                            matched = false;
                            break;
                        }
                    }
                    if (matched) {
                        for (Map.Entry<String, Integer> required : pattern.faces().entrySet()) {
                            extraFaces += Math.max(0, counts.getOrDefault(required.getKey(), 0) - required.getValue());
                        }
                        for (Map.Entry<String, Integer> count : counts.entrySet()) {
                            if (!pattern.faces().containsKey(count.getKey())) {
                                extraFaces += count.getValue();
                            }
                        }
                    }
                }
            }
            case ALL_DIFFERENT -> {
                int unique = counts.size();
                int min = pattern.min() == null ? 0 : pattern.min();
                matched = unique >= min;
                extraFaces = Math.max(0, unique - min);
            }
            case STRAIGHT -> {
                int unique = counts.size();
                int length = pattern.length() == null ? 0 : pattern.length();
                matched = unique >= length;
                extraFaces = Math.max(0, unique - length);
            }
        }
        return new PatternMatch(matched, extraFaces, counts);
    }
}
