package org.dromara.throne.engine;

import java.util.List;

/** 卡牌使用结果。失败时不消耗 CP、不移动卡牌。 */
public record CardUseResult(boolean success, String message, List<String> effects) {
    public static CardUseResult fail(String message) {
        return new CardUseResult(false, message, List.of());
    }
}
