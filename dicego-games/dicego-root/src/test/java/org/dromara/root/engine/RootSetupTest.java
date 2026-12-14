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

/** 开局布置阶段：四派系落子、隐藏信息、非法选择与自动推进 */
class RootSetupTest {

    private static RootSnapshotVO snapshot(RootEngine e, String viewer) {
        return e.snapshot(viewer, n -> true, n -> false);
    }

    @Test
    void 四人局猫选c1后鹰巢自动落在c12且除鸟巢外各有猫兵() {
        RootEngine e = new RootEngine(42L);
        e.startGame(RootTestSetup.seats("p1", "p2", "p3", "p4"));
        assertEquals(RootEngine.Phase.SETUP, e.phase());
        assertEquals(RootEngine.SetupStage.CAT_KEEP, e.setupStage());
        assertEquals(1, e.setupActorSeatNo());

        assertEquals(RootEngine.SetupResult.SUCCESS, e.setupChoice("p1",
            new RootEngine.SetupChoice("c1", null, null, null, List.of())));
        assertEquals(RootEngine.SetupStage.CAT_BUILDINGS, e.setupStage());
        for (String clearing : List.of("c2", "c4", "c9")) {
            RootSnapshotVO.SetupVO setup = snapshot(e, "p1").setup();
            String type = setup.buildings().get(0);
            assertEquals(RootEngine.SetupResult.SUCCESS, e.setupChoice("p1",
                new RootEngine.SetupChoice(clearing, type, null, null, List.of())));
        }
        // 猫三处建筑完成后，鹰巢自动落到对角 c12，随后 12 名猫兵一次布置完
        RootSnapshotVO s = snapshot(e, "p1");
        assertEquals(2, s.players().get(1).seatNo());
        assertEquals(1, e.rulerOf("c1"));
        assertEquals(2, e.rulerOf("c12"));
        assertEquals(12, s.players().get(0).warriors());
        assertEquals(4, s.players().get(0).buildings());
        assertEquals(1, s.players().get(1).buildings());

        RootSnapshotVO.ClearingVO c12 = s.clearings().stream().filter(c -> c.id().equals("c12")).findFirst().orElseThrow();
        assertTrue(c12.pieces().stream().noneMatch(p -> p.seatNo() == 1 && p.kind().equals("WARRIOR")));
        assertTrue(c12.pieces().stream().anyMatch(p -> p.seatNo() == 2
            && p.kind().equals("BUILDING") && "NEST".equals(p.subtype())));
        assertTrue(s.clearings().stream().filter(c -> c.id().equals("c1")).findFirst().orElseThrow()
            .pieces().stream().anyMatch(p -> "KEEP".equals(p.subtype())));
        assertEquals(RootEngine.SetupStage.EYRIE_LEADER, e.setupStage());
    }

    @Test
    void 非法建筑选择被拒且阶段与棋子不变() {
        RootEngine e = new RootEngine(1L);
        e.startGame(RootTestSetup.seats("p1", "p2"));
        e.setupChoice("p1", new RootEngine.SetupChoice("c1", null, null, null, List.of()));

        assertEquals(RootEngine.SetupResult.NOT_ADJACENT, e.setupChoice("p1",
            new RootEngine.SetupChoice("c7", "RECRUITER", null, null, List.of())));
        assertEquals(RootEngine.SetupResult.INVALID_CHOICE, e.setupChoice("p1",
            new RootEngine.SetupChoice("c2", "SAWMILL", null, null, List.of())));
        assertEquals(RootEngine.SetupResult.NOT_ACTOR, e.setupChoice("p2",
            new RootEngine.SetupChoice("c2", "RECRUITER", null, null, List.of())));
        assertEquals(RootEngine.SetupStage.CAT_BUILDINGS, e.setupStage());
        assertEquals(1, snapshot(e, "p1").players().get(0).buildings());
    }

    @Test
    void 无猫局鹰自选角落且猫兵步骤被跳过() {
        Map<Integer, String> seats = Map.of(2, "p2", 3, "p3");
        RootEngine e = new RootEngine(9L);
        e.startGame(seats);
        assertEquals(RootEngine.SetupStage.EYRIE_NEST, e.setupStage());
        assertEquals(2, e.setupActorSeatNo());
        assertEquals(RootEngine.SetupResult.NOT_CORNER, e.setupChoice("p2",
            new RootEngine.SetupChoice("c5", null, null, null, List.of())));
        assertEquals(RootEngine.SetupResult.SUCCESS, e.setupChoice("p2",
            new RootEngine.SetupChoice("c3", null, null, null, List.of())));
        RootSnapshotVO s = snapshot(e, "p2");
        assertEquals(3, s.players().get(0).warriors());
        assertEquals(1, s.players().get(0).buildings());
        assertEquals(RootEngine.SetupStage.EYRIE_LEADER, e.setupStage());
        RootTestSetup.complete(e, seats);
        assertEquals(RootEngine.Phase.TURN, e.phase());
    }

    @Test
    void 联盟民意私有且起手仍有三张() {
        RootEngine e = new RootEngine(5L);
        e.startGame(RootTestSetup.seats("p1", "p2", "p3", "p4"));
        RootTestSetup.complete(e, RootTestSetup.seats("p1", "p2", "p3", "p4"));

        RootSnapshotVO mine = snapshot(e, "p3");
        RootSnapshotVO other = snapshot(e, "p1");
        assertEquals(3, mine.mySupporters().size());
        assertTrue(other.mySupporters().isEmpty());
        assertEquals(3, other.players().get(2).supporterCount());
        assertEquals(0, other.players().get(2).tokens());
        assertEquals(3, mine.myHand().size());
    }

    @Test
    void 游侠按身份领取道具任务并可重叠放置() {
        RootEngine e = new RootEngine(11L);
        e.startGame(RootTestSetup.seats("p1", "p2", "p3", "p4"));
        RootTestSetup.complete(e, RootTestSetup.seats("p1", "p2", "p3", "p4"));
        RootSnapshotVO s = snapshot(e, "p4");
        RootSnapshotVO.PlayerVO vagabond = s.players().get(3);
        assertEquals("THIEF", vagabond.vagabondKey());
        assertNotNull(snapshot(e, "p1").players().get(3).vagabondKey());
        // c10 已有猫兵，游侠仍可落入
        RootSnapshotVO.ClearingVO c10 = s.clearings().stream().filter(c -> c.id().equals("c10")).findFirst().orElseThrow();
        assertTrue(c10.pieces().stream().anyMatch(p -> p.seatNo() == 4 && p.kind().equals("WARRIOR")));
        assertTrue(c10.pieces().stream().anyMatch(p -> p.seatNo() == 1 && p.kind().equals("WARRIOR")));
    }

    @Test
    void 同种子布置结果一致且布置期不能行动() {
        Map<Integer, String> seats = RootTestSetup.seats("p1", "p2", "p3", "p4");
        RootEngine first = new RootEngine(77L);
        first.startGame(seats);
        assertEquals(RootEngine.ActionResult.NOT_PLAYING,
            first.act("p1", RootAction.GATHER, RootEngine.ActionParams.NONE));
        assertFalse(first.endTurn("p1"));
        assertEquals(RootEngine.ConfirmResult.NOT_ALLOWED, first.confirmStep("p1"));
        RootTestSetup.complete(first, seats);

        RootEngine second = new RootEngine(77L);
        second.startGame(seats);
        RootTestSetup.complete(second, seats);
        assertEquals(snapshot(first, "p1").myHand().stream().map(RootSnapshotVO.CardVO::key).toList(),
            snapshot(second, "p1").myHand().stream().map(RootSnapshotVO.CardVO::key).toList());
    }
}
