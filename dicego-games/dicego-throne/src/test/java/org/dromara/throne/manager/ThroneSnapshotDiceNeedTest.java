package org.dromara.throne.manager;

import org.dromara.throne.domain.vo.ThroneSnapshotVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** 快照需把技能发动条件（骰面类型 + 数量）下发给前端展示。 */
class ThroneSnapshotDiceNeedTest {

    @Test
    void snapshotExposesDiceNeedsForSkills() {
        ThroneMatchRoom room = new ThroneMatchRoom("R1", "alice");
        ThroneSnapshotVO snapshot = room.snapshot("alice");

        assertFalse(snapshot.started());
        ThroneSnapshotVO.HeroOptionVO mage = snapshot.heroes().stream()
            .filter(h -> h.id().equals("fire-mage")).findFirst().orElseThrow();

        ThroneSnapshotVO.SkillOptionVO fireball = mage.skills().stream()
            .filter(s -> s.id().equals("fireball")).findFirst().orElseThrow();
        assertEquals(List.of(new ThroneSnapshotVO.DiceNeedVO("火焰", 3, true)), fireball.diceNeeds());
        assertEquals("火焰×3+", fireball.requirementText());

        // exact_set 按数量降序展示，多个骰面之间用顿号连接
        ThroneSnapshotVO.SkillOptionVO burst = mage.skills().stream()
            .filter(s -> s.id().equals("flame-burst")).findFirst().orElseThrow();
        assertEquals(List.of(
            new ThroneSnapshotVO.DiceNeedVO("火焰", 3, false),
            new ThroneSnapshotVO.DiceNeedVO("流星", 1, false)), burst.diceNeeds());
        assertEquals("火焰×3、流星×1", burst.requirementText());

        ThroneSnapshotVO.HeroOptionVO sentinel = snapshot.heroes().stream()
            .filter(h -> h.id().equals("iron-sentinel")).findFirst().orElseThrow();
        assertEquals("盾击×3+", sentinel.skills().get(0).requirementText());
    }

    /** 前端玩家面板需要按花色聚合骰面点数与数量，快照必须下发完整 6 面定义。 */
    @Test
    void snapshotExposesHeroDiceFaces() {
        ThroneMatchRoom room = new ThroneMatchRoom("R2", "alice");
        ThroneSnapshotVO snapshot = room.snapshot("alice");

        ThroneSnapshotVO.HeroOptionVO mage = snapshot.heroes().stream()
            .filter(h -> h.id().equals("fire-mage")).findFirst().orElseThrow();
        assertEquals(6, mage.diceFaces().size());
        assertEquals(new ThroneSnapshotVO.DiceFaceVO(1, "火焰", "🔥", "#ff6600"), mage.diceFaces().get(0));
        assertEquals(3, mage.diceFaces().stream().filter(f -> f.name().equals("火焰")).count());

        ThroneSnapshotVO.HeroOptionVO sentinel = snapshot.heroes().stream()
            .filter(h -> h.id().equals("iron-sentinel")).findFirst().orElseThrow();
        assertEquals(6, sentinel.diceFaces().size());
        assertEquals("盾击", sentinel.diceFaces().get(0).name());
    }

    /** 前端需要在状态 token 上悬浮展示效果说明，快照必须下发英雄专属 token 定义。 */
    @Test
    void snapshotExposesHeroTokenDefinitions() {
        ThroneMatchRoom room = new ThroneMatchRoom("R3", "alice");
        ThroneSnapshotVO snapshot = room.snapshot("alice");

        ThroneSnapshotVO.HeroOptionVO mage = snapshot.heroes().stream()
            .filter(h -> h.id().equals("fire-mage")).findFirst().orElseThrow();
        assertEquals(4, mage.tokens().size());
        ThroneSnapshotVO.TokenOptionVO burn = mage.tokens().stream()
            .filter(t -> t.type().equals("BURN")).findFirst().orElseThrow();
        assertEquals("灼烧", burn.name());
        assertEquals(1, burn.maxStacks());
        assertEquals(true, burn.debuff());
        assertEquals("维持阶段受到2点伤害，持续", burn.description());

        ThroneSnapshotVO.HeroOptionVO sentinel = snapshot.heroes().stream()
            .filter(h -> h.id().equals("iron-sentinel")).findFirst().orElseThrow();
        ThroneSnapshotVO.TokenOptionVO wall = sentinel.tokens().stream()
            .filter(t -> t.type().equals("IRON_WALL")).findFirst().orElseThrow();
        assertEquals("铁壁", wall.name());
        assertEquals(false, wall.debuff());
    }
}
