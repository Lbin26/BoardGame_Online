package org.dromara.throne.manager;

import java.util.List;

/**
 * 对局胜者。多人局允许并列（同归于尽 / 同时出局），因此主模型是列表；
 * 单值访问器保留给 2 人局与既有协议消费方。
 */
public record Winner(List<String> winnerIds, List<String> winnerNames) {

    public Winner(String winnerId, String winnerName) {
        this(List.of(winnerId), List.of(winnerName));
    }

    public String winnerId() {
        return winnerIds.isEmpty() ? null : winnerIds.get(0);
    }

    public String winnerName() {
        return winnerNames.isEmpty() ? null : winnerNames.get(0);
    }
}
