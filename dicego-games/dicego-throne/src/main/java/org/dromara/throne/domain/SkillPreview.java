package org.dromara.throne.domain;

import java.util.List;

/**
 * 技能释放前的预估：伤害区间已计入当前骰面、升级加成与目标身上的指示物，
 * 防御掷骰与附投骰是随机值，只给区间。tokens 中的 optional 项由玩家勾选后再释放。
 */
public record SkillPreview(
    String skillId,
    String skillName,
    int damageMin,
    int damageMax,
    int heal,
    List<TokenEffect> tokens,
    List<String> notes
) {

    public record TokenEffect(
        String key,
        String type,
        String name,
        String description,
        boolean optional,
        boolean applied,
        int stacks,
        String detail
    ) {
    }
}
