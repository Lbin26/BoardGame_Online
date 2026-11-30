package org.dromara.throne.domain;

import java.util.List;

/** 当前投掷状态。rerollsLeft 在首次投掷时为 MAX_REROLLS，每次重投减 1。 */
public record DiceRollState(
    List<Integer> values,
    List<String> faces,
    List<Boolean> keptDice,
    int rerollsLeft,
    int maxRerolls
) {
    public DiceRollState {
        values = List.copyOf(values);
        faces = List.copyOf(faces);
        keptDice = List.copyOf(keptDice);
    }
}
