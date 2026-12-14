package org.dromara.root.engine;

import org.dromara.root.domain.vo.RootSnapshotVO;
import org.dromara.root.enums.RootAction;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 战斗模型：d12 双骰、攻高守低、森林联盟游击战换骰、命中上限与战斗牌效果 */
class RootBattleTest {

    private static RootEngine engine(int[] dice, String... names) {
        Queue<Integer> q = new ArrayDeque<>();
        for (int d : dice) q.add(d);
        RootEngine e = new RootEngine(1L, () -> q.isEmpty() ? 0 : q.poll());
        Map<Integer, String> seats = RootTestSetup.seats(names);
        e.startGame(seats);
        RootTestSetup.complete(e, seats);
        // 黎明自动推进；清空随机手牌，战斗牌效果由各用例显式注入
        for (int i = 1; i <= names.length; i++) RootTestSetup.setHand(e, i);
        return e;
    }

    private static RootEngine.ActionParams battle(String clearingId, int seat) {
        return new RootEngine.ActionParams(seat, clearingId, null, null, 0);
    }

    @Test
    void 攻击方取高骰防守方取低骰且命中受士兵数上限约束() {
        // c12 是狐色角落，鹰巢 3 兵；猫从 c8 移 1 兵过去发起攻击
        RootEngine e = engine(new int[]{3, 1}, "p1", "p2");
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.MOVE,
            new RootEngine.ActionParams(null, "c8", "c12", null, 1)));
        RootEngine.BattleRoll r = null;
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.BATTLE, battle("c12", 2)));
        r = e.lastBattle();
        assertEquals(3, r.die1());
        assertEquals(1, r.die2());
        assertEquals(3, r.attackerRoll());
        assertEquals(1, r.defenderRoll());
        assertFalse(r.guerrilla());
        // 攻方 1 兵 → 命中上限 1；守方 3 兵 → 命中 1
        assertEquals(1, r.attackerHits());
        assertEquals(1, r.defenderHits());
        RootSnapshotVO s = e.snapshot("p1", n -> true, n -> false);
        RootSnapshotVO.ClearingVO c12 = s.clearings().stream().filter(c -> c.id().equals("c12")).findFirst().get();
        assertTrue(c12.pieces().stream().anyMatch(p -> p.seatNo() == 2 && p.kind().equals("WARRIOR") && p.count() == 2));
    }

    @Test
    void 森林联盟防守自动取高骰且无士兵时攻击方额外命中() {
        // 2 号座位是鹰，3 号座位是联盟；把同情标记放到 c5 作为防守目标
        RootEngine e = engine(new int[]{3, 1}, "p1", "p2", "p3");
        RootTestSetup.addPieces(e, "c5", 3, 0, 1);
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.BATTLE, battle("c5", 3)));
        RootEngine.BattleRoll r = e.lastBattle();
        assertTrue(r.guerrilla());
        assertEquals(1, r.attackerRoll());   // 联盟防守：攻击方拿低骰
        assertEquals(3, r.defenderRoll());   // 联盟拿高骰
        assertEquals(2, r.attackerHits());   // 守方 0 士兵 → 掷骰命中 1 + 额外 1
        assertEquals(0, r.defenderHits());   // 联盟无士兵，无法造成命中
    }

    @Test
    void 联盟进攻时同样取高骰() {
        RootEngine e = engine(new int[]{1, 3}, "p1", "p2", "p3");
        // 让 p3 行动：每人结束 → 仅确认夜晚一次（黎明自动推进），p1、p2 各一次
        for (String turn : List.of("p1", "p2")) {
            assertTrue(e.endTurn(turn));
            for (String n : List.of("p1", "p2", "p3")) e.confirmStep(n);
        }
        assertEquals(3, e.currentSeatNo());
        // c1 有猫兵；给联盟 2 兵发起进攻，占据上风
        RootTestSetup.addPieces(e, "c1", 3, 2, 0);
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p3", RootAction.BATTLE, battle("c1", 1)));
        RootEngine.BattleRoll r = e.lastBattle();
        assertEquals(3, r.attackerRoll());
        assertEquals(1, r.defenderRoll());
        assertFalse(r.guerrilla());
    }

    @Test
    void 伏击造成两点伤害且侦察队可免疫() {
        RootEngine e = engine(new int[]{3, 1}, "p1", "p2");
        RootEngine.Card ambush = RootTestSetup.card("card-ambushfox");
        RootTestSetup.setHand(e, 2, ambush);
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.MOVE,
            new RootEngine.ActionParams(null, "c8", "c12", null, 1)));
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.BATTLE, battle("c12", 2)));
        RootEngine.BattleRoll r = e.lastBattle();
        assertEquals(2, r.attackerHits()); // 1 掷骰 + 2 伏击，但守方只有 1 兵 → 实际移除 1
        assertTrue(e.snapshot("p1", n -> true, n -> false).events().stream()
            .anyMatch(ev -> ev.code().equals("BATTLE") && ev.data().containsKey("ambushHits")));

        RootEngine e2 = engine(new int[]{3, 1}, "p1", "p2");
        RootTestSetup.setHand(e2, 2, RootTestSetup.card("card-ambushfox"));
        RootTestSetup.setHand(e2, 1, RootTestSetup.card("card-scoutingparty"));
        assertEquals(RootEngine.ActionResult.SUCCESS, e2.act("p1", RootAction.MOVE,
            new RootEngine.ActionParams(null, "c8", "c12", null, 1)));
        assertEquals(RootEngine.ActionResult.SUCCESS, e2.act("p1", RootAction.BATTLE, battle("c12", 2)));
        assertEquals(1, e2.lastBattle().attackerHits());
    }

    @Test
    void 甲匠忽略掷骰伤害但额外命中仍生效() {
        RootEngine e = engine(new int[]{3, 1}, "p1", "p2");
        RootTestSetup.setHand(e, 1, RootTestSetup.card("card-armorers"), RootTestSetup.card("card-brutaltactics"));
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.MOVE,
            new RootEngine.ActionParams(null, "c8", "c12", null, 1)));
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.BATTLE, battle("c12", 2)));
        RootEngine.BattleRoll r = e.lastBattle();
        assertEquals(1, r.attackerHits());  // 只有残暴战术的额外 1 点
        // 残暴战术让防守方 +1 声望
        RootSnapshotVO s = e.snapshot("p1", n -> true, n -> false);
        assertEquals(1, s.players().get(1).vp());
    }

    @Test
    void 工兵为防守方增加一点命中() {
        RootEngine e = engine(new int[]{3, 1}, "p1", "p2");
        RootTestSetup.setHand(e, 2, RootTestSetup.card("card-sappers"));
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.MOVE,
            new RootEngine.ActionParams(null, "c8", "c12", null, 1)));
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.BATTLE, battle("c12", 2)));
        assertEquals(2, e.lastBattle().defenderHits());
    }

    @Test
    void 游侠棋子不可移除命中改为失去物品() {
        RootEngine e = engine(new int[]{1, 0}, "p1", "p2", "p3", "p4");
        // 游侠 SETUP 放在 c10，猫从 c9 移 1 兵过去
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.MOVE,
            new RootEngine.ActionParams(null, "c9", "c10", null, 1)));
        int before = RootTestSetup.itemCount(e, 4);
        assertTrue(before > 0);
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.BATTLE, battle("c10", 4)));
        assertEquals(before - 1, RootTestSetup.itemCount(e, 4));
        RootSnapshotVO s = e.snapshot("p4", n -> true, n -> false);
        RootSnapshotVO.ClearingVO c10 = s.clearings().stream().filter(c -> c.id().equals("c10")).findFirst().get();
        assertTrue(c10.pieces().stream().anyMatch(p -> p.seatNo() == 4 && p.kind().equals("WARRIOR") && p.count() == 1));
    }

    @Test
    void 攻击方目标清空地无士兵时拒绝战斗() {
        RootEngine e = engine(new int[]{3, 1}, "p1", "p2");
        assertEquals(RootEngine.ActionResult.NO_RESOURCE,
            e.act("p1", RootAction.BATTLE, battle("c12", 2)));
        assertEquals(RootEngine.ActionResult.INVALID_TARGET,
            e.act("p1", RootAction.BATTLE, battle("c1", 2)));
    }
}
