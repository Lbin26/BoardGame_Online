package org.dromara.throne.domain.vo;

import org.dromara.throne.domain.GameState;
import org.dromara.throne.domain.PlayerPrivateState;

import java.util.List;

/**
 * 快照。gameState 对所有玩家一致且不含手牌内容；self 只属于收件人。
 * 等待阶段 gameState/self 为 null，仅提供英雄选项。
 */
public record ThroneSnapshotVO(
    boolean started,
    GameState gameState,
    PlayerPrivateState self,
    List<HeroOptionVO> heroes
) {
    /** 英雄选项。diceFaces 是该英雄的 6 面骰定义，tokens 是其专属状态指示物定义。 */
    public record HeroOptionVO(
        String id,
        String name,
        String description,
        List<SkillOptionVO> skills,
        List<DiceFaceVO> diceFaces,
        List<TokenOptionVO> tokens
    ) {
    }

    /** 单个骰面：点数 value、花色 name，icon/color 供前端展示。 */
    public record DiceFaceVO(int value, String name, String icon, String color) {
    }

    /**
     * 英雄专属状态指示物定义。前端据此把玩家身上的 type 码渲染成图标+中文名，
     * 并在悬浮时展示 description（效果说明）；debuff 决定配色。
     */
    public record TokenOptionVO(
        String type,
        String name,
        String description,
        int maxStacks,
        boolean debuff
    ) {
    }

    /**
     * 技能选项。diceNeeds 是发动该技能所需的骰面及数量，前端据此渲染「骰型需求」；
     * requirementText 是同一信息的展示文案，供不支持结构化渲染的客户端兜底。
     */
    public record SkillOptionVO(
        String id,
        String name,
        String description,
        List<DiceNeedVO> diceNeeds,
        String requirementText
    ) {
    }

    /** atLeast=true 表示「至少 N 个」，false 表示「恰好 N 个」。 */
    public record DiceNeedVO(String faceName, int count, boolean atLeast) {
    }
}
