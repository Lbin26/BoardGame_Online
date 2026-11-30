package org.dromara.throne.domain;

import org.dromara.throne.enums.TurnPhase;

import java.util.List;
import java.util.Map;

/** 公共游戏状态：所有玩家看到的版本，players 中绝不包含手牌内容。 */
public record GameState(
    String roomId,
    TurnPhase phase,
    String currentPlayerId,
    int roundNumber,
    Map<String, PlayerPublicState> players,
    List<String> turnOrder,
    DiceRollState diceRoll,
    String winnerId,
    List<String> winnerIds,
    List<GameLogEntry> log
) {
    /** 兼容 2 人局的旧构造：单胜者自动转成单元素列表。 */
    public GameState(String roomId, TurnPhase phase, String currentPlayerId, int roundNumber,
                     Map<String, PlayerPublicState> players, List<String> turnOrder, DiceRollState diceRoll,
                     String winnerId, List<GameLogEntry> log) {
        this(roomId, phase, currentPlayerId, roundNumber, players, turnOrder, diceRoll,
            winnerId, winnerId == null ? List.of() : List.of(winnerId), log);
    }
}
