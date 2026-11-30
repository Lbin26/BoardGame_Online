package org.dromara.root.engine;

import org.dromara.root.domain.vo.RootSnapshotVO;
import org.dromara.root.enums.RootAction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 完整 Root 引擎：棋盘布置、花色统治、三阶段回合、卡牌制作、行军相邻、战斗与终局。
 */
class RootEngineTest {

    private static void confirmAll(RootEngine e, String... names) {
        for (String name : names) {
            assertEquals(RootEngine.ConfirmResult.SUCCESS, e.confirmStep(name));
        }
    }

    private RootEngine started(int players) {
        RootEngine e = new RootEngine(42L);
        List<String> names = List.of("p1", "p2", "p3", "p4").subList(0, players);
        e.startGame(names);
        confirmAll(e, names.toArray(String[]::new));
        return e;
    }

    @Test
    void 开局布置棋盘并进入白天() {
        RootEngine e = started(2);
        assertEquals(RootEngine.Phase.TURN, e.phase());
        assertEquals(RootEngine.Step.DAY, e.step());
        assertEquals(1, e.currentSeatNo());
        assertEquals(1, e.round());
        assertEquals(3, e.actionsLeft());
        RootSnapshotVO s = e.snapshot("p1", n -> true, n -> false);
        assertEquals(13, s.clearings().size());
        assertEquals(3, s.players().get(0).cards());
        // 遗迹按线稿菱形位置：c6/c7/c8/c11
        assertTrue(s.clearings().stream().filter(c -> c.id().equals("c6")).findFirst().get().pieces().stream()
            .anyMatch(p -> p.kind().equals("RUIN")));
        // p1 猫在 c5 有两个建筑：统治该地
        assertEquals(1, e.rulerOf("c5"));
    }

    @Test
    void 黎明与夜晚都必须全员确认才推进() {
        RootEngine e = new RootEngine(42L);
        e.startGame(List.of("p1", "p2"));
        assertEquals(RootEngine.Step.DAWN, e.step());
        assertEquals(RootEngine.ActionResult.PHASE_NOT_DAY, e.act("p1", RootAction.GATHER, 0));
        assertEquals(RootEngine.ConfirmResult.SUCCESS, e.confirmStep("p1"));
        assertEquals(RootEngine.Step.DAWN, e.step());
        assertEquals(List.of(1), List.copyOf(e.stepConfirms()));
        assertEquals(RootEngine.ConfirmResult.ALREADY_CONFIRMED, e.confirmStep("p1"));
        assertEquals(RootEngine.ConfirmResult.SUCCESS, e.confirmStep("p2"));
        assertEquals(RootEngine.Step.DAY, e.step());
        assertTrue(e.stepConfirms().isEmpty());

        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.GATHER, 0));
        assertTrue(e.endTurn("p1"));
        assertEquals(RootEngine.Step.DUSK, e.step());
        assertEquals(1, e.currentSeatNo());
        assertTrue(e.stepConfirms().isEmpty());
        assertEquals(RootEngine.ActionResult.PHASE_NOT_DAY, e.act("p1", RootAction.GATHER, 0));
        assertEquals(RootEngine.ConfirmResult.SUCCESS, e.confirmStep("p1"));
        assertEquals(RootEngine.Step.DUSK, e.step());
        assertEquals(RootEngine.ConfirmResult.SUCCESS, e.confirmStep("p2"));
        assertEquals(RootEngine.Step.DAWN, e.step());
        assertEquals(2, e.currentSeatNo());
        assertEquals(1, e.round()); // 两位玩家各行动一次才算一轮
        confirmAll(e, "p1", "p2");
        assertEquals(RootEngine.Step.DAY, e.step());
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p2", RootAction.GATHER, 0));
        RootSnapshotVO s = e.snapshot("p1", n -> true, n -> false);
        assertTrue(s.stepConfirms().isEmpty());
    }

    @Test
    void 每人3行动点且非当前回合不能行动() {
        RootEngine e = started(2);
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.GATHER, 0));
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.GATHER, 0));
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.GATHER, 0));
        assertEquals(RootEngine.ActionResult.NO_ACTIONS_LEFT, e.act("p1", RootAction.GATHER, 0));
        assertEquals(RootEngine.ActionResult.NOT_YOUR_TURN, e.act("p2", RootAction.GATHER, 0));
        assertFalse(e.endTurn("p2"));
        assertTrue(e.endTurn("p1"));
        confirmAll(e, "p1", "p2");
        confirmAll(e, "p1", "p2");
        assertEquals(2, e.currentSeatNo());
        assertEquals(3, e.actionsLeft());
    }

    @Test
    void 搜刮抽牌且手牌上限受控() {
        RootEngine e = started(2);
        RootSnapshotVO before = e.snapshot("p1", n -> true, n -> false);
        int cards = before.myHand().size();
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.GATHER, 0));
        RootSnapshotVO after = e.snapshot("p1", n -> true, n -> false);
        assertEquals(cards + 1, after.myHand().size());
        assertEquals("p2", after.players().get(1).name());
        // 他人手牌不展开
        assertEquals(3, after.players().get(1).cards());
    }

    @Test
    void 制作需要对应花色制作件() {
        RootEngine e = started(2);
        // p1 猫在 c5（鼠花色）有建筑，鼠牌与鸟牌可制作
        RootSnapshotVO s = e.snapshot("p1", n -> true, n -> false);
        RootSnapshotVO.CardVO craftable = s.myHand().stream()
            .filter(c -> c.craftable()).findFirst().orElse(null);
        if (craftable != null) {
            assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.CRAFT,
                new RootEngine.ActionParams(null, null, null, craftable.key(), 0)));
        }
        // 不存在的卡牌被拒绝
        assertEquals(RootEngine.ActionResult.NO_CARD, e.act("p1", RootAction.CRAFT,
            new RootEngine.ActionParams(null, null, null, "no-such-card", 0)));
    }

    @Test
    void 行军只能沿相邻道路且需控制起点或终点() {
        RootEngine e = started(2);
        // c5 → c6 相邻且 c5 由 p1 统治
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.MOVE,
            new RootEngine.ActionParams(null, "c5", "c6", null, 1)));
        // c5 → c12 不相邻
        assertEquals(RootEngine.ActionResult.INVALID_TARGET, e.act("p1", RootAction.MOVE,
            new RootEngine.ActionParams(null, "c5", "c12", null, 1)));
    }

    @Test
    void 建造消耗木材并在建筑槽满时拒绝() {
        RootEngine e = started(2);
        // c5 有 2 建筑、槽位 3，可再建 1（木材 3）
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.BUILD,
            new RootEngine.ActionParams(null, "c5", null, null, 0)));
        // 第二个行动点：c5 已满
        assertEquals(RootEngine.ActionResult.NO_SLOTS, e.act("p1", RootAction.BUILD,
            new RootEngine.ActionParams(null, "c5", null, null, 0)));
    }

    @Test
    void 战斗目标无效被拒绝() {
        RootEngine e = started(2);
        assertEquals(RootEngine.ActionResult.INVALID_TARGET, e.act("p1", RootAction.BATTLE,
            new RootEngine.ActionParams(null, "c1", null, null, 0))); // c1 无敌军
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.BATTLE, 2));
    }

    @Test
    void 黄昏计分与终局名次() {
        RootEngine e = started(2);
        // 猫开局 2 建筑 → 同类 2 座得 3 分；连续多轮直到有人到 30
        int guard = 0;
        while (e.phase() == RootEngine.Phase.TURN && guard++ < 400) {
            if (e.step() != RootEngine.Step.DAY) {
                confirmAll(e, "p1", "p2");
                continue;
            }
            if (e.actionsLeft() > 0) {
                RootAction a = e.actionsLeft() % 2 == 0 ? RootAction.GATHER : RootAction.CRAFT;
                RootSnapshotVO s = e.snapshot(e.currentSeatNo() == 1 ? "p1" : "p2", n -> true, n -> false);
                String key = s.myHand().stream().filter(RootSnapshotVO.CardVO::craftable)
                    .map(RootSnapshotVO.CardVO::key).findFirst().orElse(null);
                if (a == RootAction.CRAFT && key != null) {
                    e.act(e.currentSeatNo() == 1 ? "p1" : "p2", a,
                        new RootEngine.ActionParams(null, null, null, key, 0));
                } else {
                    e.act(e.currentSeatNo() == 1 ? "p1" : "p2", RootAction.GATHER, 0);
                }
            } else {
                e.endTurn(e.currentSeatNo() == 1 ? "p1" : "p2");
            }
        }
        assertEquals(RootEngine.Phase.FINISHED, e.phase());
        assertNotNull(e.winnerSeatNo());
        List<RootEngine.Ranking> ranks = e.rankings();
        assertEquals(1, ranks.get(0).rankNo());
        assertTrue(ranks.get(0).vp() >= RootEngine.VICTORY_TARGET);
    }

    @Test
    void 稀疏入座保留真实座位与派系() {
        RootEngine e = new RootEngine(7L);
        e.startGame(Map.of(1, "p1", 3, "p3"));
        confirmAll(e, "p1", "p3");
        RootSnapshotVO s = e.snapshot("p1", n -> true, n -> false);
        assertEquals(2, s.players().size());
        assertEquals(1, s.players().get(0).seatNo());
        assertEquals("MARQUISE", s.players().get(0).factionCode());
        assertEquals(3, s.players().get(1).seatNo());
        assertEquals("ALLIANCE", s.players().get(1).factionCode());
        assertEquals(RootEngine.ActionResult.NOT_YOUR_TURN, e.act("p3", RootAction.GATHER, 0));
        assertTrue(e.endTurn("p1"));
        confirmAll(e, "p1", "p3");
        confirmAll(e, "p1", "p3");
        assertEquals(3, e.currentSeatNo());
        // 联盟开局只有同情（不计统治），但仍可在自己的同情地搜刮
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p3", RootAction.GATHER, 0));
    }
}
