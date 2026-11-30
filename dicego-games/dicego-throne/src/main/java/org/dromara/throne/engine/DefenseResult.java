package org.dromara.throne.engine;

import java.util.List;

/** 防御结算结果。blocked 为格挡量，FIRE_SHIELD 模式下恒为 0 但会产生反伤效果。 */
public record DefenseResult(int blocked, List<String> effects) {
    public DefenseResult {
        effects = List.copyOf(effects);
    }
}
