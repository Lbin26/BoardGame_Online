package org.dromara.throne.engine;

import org.dromara.throne.config.HeroRegistry;
import org.dromara.throne.domain.DicePattern;
import org.dromara.throne.enums.PatternType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class DiceEngineTest {
    private final DiceEngine engine = new DiceEngine(new Random(42));

    private DicePattern count(String face, int min) {
        return new DicePattern(PatternType.COUNT, face, min, null, null);
    }

    @Test
    void rollsFiveD6WithInjectedRandom() {
        List<Integer> values = engine.roll(5);
        assertEquals(5, values.size());
        assertTrue(values.stream().allMatch(v -> v >= 1 && v <= 6));
    }

    @Test
    void translatesValuesToHeroFaces() {
        List<String> faces = engine.translateFaces(List.of(1, 2, 3, 4, 5), HeroRegistry.fireMage());
        assertEquals(List.of("火焰", "火焰", "火焰", "燃烧", "火魂"), faces);
        assertEquals(List.of("未知"), engine.translateFaces(List.of(9), HeroRegistry.fireMage()));
    }

    @Test
    void countPatternChecksMinimumAndExtraFaces() {
        List<String> faces = List.of("火焰", "火焰", "火焰", "燃烧", "火魂");
        PatternMatch match = engine.matchPattern(faces, count("火焰", 3));
        assertTrue(match.matched());
        assertEquals(0, match.extraFaces());
        assertEquals(1, match.faceCounts().get("燃烧"));

        PatternMatch excess = engine.matchPattern(faces, count("火焰", 2));
        assertEquals(1, excess.extraFaces());
        assertFalse(engine.matchPattern(faces, count("火焰", 4)).matched());
    }

    @Test
    void exactSetCountsMissingFacesAndExtras() {
        Map<String, Integer> required = Map.of("火焰", 3, "流星", 1);
        DicePattern pattern = new DicePattern(PatternType.EXACT_SET, null, null, required, null);

        PatternMatch ok = engine.matchPattern(List.of("火焰", "火焰", "火焰", "流星", "火魂"), pattern);
        assertTrue(ok.matched());
        assertEquals(1, ok.extraFaces(), "未列入要求的火魂也算额外面");

        PatternMatch bad = engine.matchPattern(List.of("火焰", "火焰", "流星", "火魂", "火魂"), pattern);
        assertFalse(bad.matched());
    }

    @Test
    void allDifferentAndStraightUseUniqueFaceCount() {
        assertTrue(engine.matchPattern(List.of("甲", "乙", "丙", "丁"),
            new DicePattern(PatternType.ALL_DIFFERENT, null, 4, null, null)).matched());
        assertFalse(engine.matchPattern(List.of("甲", "甲", "丙", "丁"),
            new DicePattern(PatternType.STRAIGHT, null, null, null, 4)).matched());
        assertTrue(engine.matchPattern(List.of("甲", "乙", "丙", "丁"),
            new DicePattern(PatternType.STRAIGHT, null, null, null, 4)).matched());
    }
}
