package org.dromara.root.engine;

import org.dromara.root.domain.vo.RootSnapshotVO;
import org.dromara.root.enums.RootAction;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 区域控制判定与制作件（锻造费用）统计的官方口径用例 */
class RootControlTest {

    private RootEngine fourPlayers() {
        Map<Integer, String> seats = RootTestSetup.seats("p1", "p2", "p3", "p4");
        RootEngine e = new RootEngine(42L);
        e.startGame(seats);
        RootTestSetup.complete(e, seats); // 黎明自动推进，无需确认
        return e;
    }

    @Test
    void 城堡是标记不计入统治与建筑统计() {
        RootEngine e = fourPlayers();
        // c1 为城堡格：1 名猫兵 + KEEP，官方 KEEP 是标记，统治分应为 1
        assertEquals(1, e.ruleScore(1, "c1"));
        assertEquals(1, e.rulerOf("c1"));
        assertFalse(e.buildingCountsAt("c1").containsKey("KEEP"));
        assertTrue(e.buildingTypes(1).containsKey("KEEP"));
    }

    @Test
    void 平局无人统治且同情标记不计入() {
        RootEngine e = fourPlayers();
        // c6 原本只有 1 猫兵；加 1 联盟兵形成平局
        RootTestSetup.addPieces(e, "c6", 3, 1, 0);
        assertEquals(1, e.ruleScore(1, "c6"));
        assertEquals(1, e.ruleScore(3, "c6"));
        assertEquals(0, e.rulerOf("c6"));

        // 再加 3 同情：同情仍是标记不计分，平局状态不变
        RootTestSetup.addPieces(e, "c6", 3, 0, 3);
        assertEquals(1, e.ruleScore(3, "c6"));
        assertEquals(0, e.rulerOf("c6"));
    }

    @Test
    void 游侠棋子不计入统治() {
        RootEngine e = fourPlayers();
        // c6 原本 1 猫兵；放 5 枚游侠棋子也不能改变统治
        RootTestSetup.addPieces(e, "c6", 4, 5, 0);
        assertEquals(0, e.ruleScore(4, "c6"));
        assertEquals(1, e.rulerOf("c6"));
    }

    @Test
    void 建筑子类型按清空地与全场分别统计() {
        RootEngine e = fourPlayers();
        int placed = 0;
        for (RootBoard.Clearing c : RootBoard.CLEARINGS) {
            for (int n : e.buildingCountsAt(c.id()).values()) placed += n;
        }
        // 猫开局 3 座建筑 + 鹰巢 1 座；KEEP 是标记不计入
        assertEquals(4, placed);
        assertEquals(1, e.buildingTypes(1).getOrDefault("WORKSHOP", 0));
        assertEquals(1, e.buildingTypes(1).getOrDefault("SAWMILL", 0));
        assertEquals(1, e.buildingTypes(1).getOrDefault("RECRUITER", 0));
    }

    @Test
    void 猫的花色工坊数决定制作费用是否达标() {
        RootEngine e = fourPlayers();
        RootTestSetup.setHand(e, 1, RootTestSetup.card("card-bakesale"));
        // 只有 1 座工坊时，2 费兔卡不可制作
        assertTrue(e.craftPieces(1).get("RABBIT") < 2 || e.craftPieces(1).get("BIRD") >= 2);
        RootEngine.ActionResult denied = e.act("p1", RootAction.CRAFT,
            new RootEngine.ActionParams(null, null, null, "card-bakesale", 0));
        assertEquals(RootEngine.ActionResult.NO_RESOURCE, denied);

        // 在两处兔清空地各补一座工坊后即可制作
        RootTestSetup.addBuilding(e, "c5", 1, "WORKSHOP");
        RootTestSetup.addBuilding(e, "c3", 1, "WORKSHOP");
        assertTrue(e.craftPieces(1).get("RABBIT") >= 2);
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.CRAFT,
            new RootEngine.ActionParams(null, null, null, "card-bakesale", 0)));
    }

    @Test
    void 鸟卡可用任意花色制作件() {
        RootEngine e = fourPlayers();
        // 甲匠为 BIRD 花色、1 费；猫在任意花色有工坊即可
        RootTestSetup.setHand(e, 1, RootTestSetup.card("card-armorers"));
        assertEquals(1, e.craftPieces(1).get("BIRD"));
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p1", RootAction.CRAFT,
            new RootEngine.ActionParams(null, null, null, "card-armorers", 0)));
    }

    @Test
    void 游侠物品与联盟同情按各自口径计入制作件() {
        RootEngine e = fourPlayers();
        RootTestSetup.setItems(e, 4, 3);
        assertEquals(3, e.craftPieces(4).get("MOUSE"));
        assertEquals(3, e.craftPieces(4).get("BIRD"));

        // 联盟在 c5（兔）放 2 同情；c9（狐）放 1 同情
        RootTestSetup.addPieces(e, "c5", 3, 0, 2);
        RootTestSetup.addPieces(e, "c9", 3, 0, 1);
        assertEquals(2, e.craftPieces(3).get("RABBIT"));
        assertEquals(1, e.craftPieces(3).get("FOX"));
        assertEquals(3, e.craftPieces(3).get("BIRD"));
    }

    @Test
    void 快照下发统治分建筑统计与制作件() {
        RootEngine e = fourPlayers();
        RootSnapshotVO s = e.snapshot("p1", n -> true, n -> false);
        RootSnapshotVO.ClearingVO c1 = s.clearings().stream()
            .filter(c -> c.id().equals("c1")).findFirst().orElseThrow();
        assertEquals(1, c1.rulerSeatNo());
        assertTrue(c1.ruleScores().stream().anyMatch(r -> r.seatNo() == 1 && r.score() == 1));
        assertFalse(c1.buildingCounts().containsKey("KEEP"));
        assertTrue(s.players().get(0).craftPieces().containsKey("RABBIT"));
    }
}
