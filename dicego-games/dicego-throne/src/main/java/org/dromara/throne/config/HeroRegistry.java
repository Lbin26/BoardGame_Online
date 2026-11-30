package org.dromara.throne.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.throne.domain.HeroDefinition;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 英雄配置的单一入口。英雄数值全在 resources/throne/heroes/*.json，
 * Java 侧不再按 skill id 硬编码数值。
 */
public final class HeroRegistry {
    public static final String FIRE_MAGE = "fire-mage";
    public static final String IRON_SENTINEL = "iron-sentinel";

    private static final List<String> RESOURCES = List.of(
        "/throne/heroes/fire-mage.json",
        "/throne/heroes/iron-sentinel.json"
    );

    private static final Map<String, HeroDefinition> HEROES = load();

    private HeroRegistry() {
    }

    private static Map<String, HeroDefinition> load() {
        ObjectMapper mapper = new ObjectMapper();
        return RESOURCES.stream()
            .map(path -> {
                try (InputStream in = HeroRegistry.class.getResourceAsStream(path)) {
                    if (in == null) {
                        throw new IllegalStateException("缺少英雄配置: " + path);
                    }
                    return mapper.readValue(in, HeroDefinition.class);
                } catch (IOException e) {
                    throw new IllegalStateException("读取英雄配置失败: " + path, e);
                }
            })
            .collect(Collectors.toUnmodifiableMap(HeroDefinition::id, Function.identity()));
    }

    public static HeroDefinition get(String heroId) {
        return HEROES.get(heroId);
    }

    public static HeroDefinition fireMage() {
        return HEROES.get(FIRE_MAGE);
    }

    public static HeroDefinition ironSentinel() {
        return HEROES.get(IRON_SENTINEL);
    }

    public static Map<String, HeroDefinition> all() {
        return HEROES;
    }
}
