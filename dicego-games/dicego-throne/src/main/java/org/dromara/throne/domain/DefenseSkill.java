package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.dromara.throne.enums.TokenType;

/**
 * 防御能力定义。mode = BLOCK 时 4+ 格挡；mode = FIRE_SHIELD 时不格挡，
 * 按 counterFace 反伤、按 masteryFace 获得专精，配置驱动，不按英雄 id 分支。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DefenseSkill(
    String name,
    int baseDice,
    String description,
    String mode,
    String counterFace,
    String masteryFace,
    TokenType masteryToken
) {
    public String mode() {
        return mode == null ? "BLOCK" : mode;
    }
}
