package org.dromara.root.engine;

import org.dromara.root.domain.vo.RootSnapshotVO;
import org.dromara.root.enums.RootAction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 行军：控制判定、任意棋子组合、联盟戒严民意牌与游侠敏捷。 */
class RootMoveTest {

    private static void confirmAll(RootEngine e) {
        for (String name : List.of("p1", "p2", "p3", "p4")) {
            assertEquals(RootEngine.ConfirmResult.SUCCESS, e.confirmStep(name));
        }
    }

    /** 布置四人局并推进到指定座位的白天 */
    private static RootEngine dayOf(int seatNo) {
        RootEngine e = new RootEngine(7L);
        Map<Integer, String> seats = RootTestSetup.seats("p1", "p2", "p3", "p4");
        e.startGame(seats);
        RootTestSetup.complete(e, seats); // 黎明自动推进，无需确认
        for (int i = 1; i < seatNo; i++) {
            assertTrue(e.endTurn("p" + i));
            confirmAll(e); // 仅夜晚确认，黎明自动推进
        }
        assertEquals(RootEngine.Step.DAY, e.step());
        assertEquals(seatNo, e.currentSeatNo());
        return e;
    }

    private static RootSnapshotVO snapshot(RootEngine e) {
        return e.snapshot(null, n -> true, n -> false);
    }

    private static int piecesAt(RootEngine e, String clearingId, int seatNo, String kind, String subtype) {
        return snapshot(e).clearings().stream()
            .filter(c -> c.id().equals(clearingId)).findFirst().orElseThrow().pieces().stream()
            .filter(p -> p.seatNo() == seatNo && p.kind().equals(kind)
                && (subtype == null || subtype.equals(p.subtype())))
            .mapToInt(RootSnapshotVO.PieceVO::count).sum();
    }

    private static RootEngine.ActionParams move(String from, String to, Map<String, Integer> pieces) {
        return new RootEngine.ActionParams(null, from, to, null, 0, pieces);
    }

    @Test
    void 起点与终点均非己方统治时不能行军() {
        RootEngine e = dayOf(3); // 联盟
        // c7/c8 都是猫 1 兵 + 联盟 1 兵，并列无人统治
        RootTestSetup.addPieces(e, "c7", 3, 1, 0);
        RootTestSetup.addPieces(e, "c8", 3, 1, 0);
        assertEquals(0, e.rulerOf("c7"));
        assertEquals(0, e.rulerOf("c8"));
        assertEquals(RootEngine.ActionResult.NOT_CONTROLLED,
            e.act("p3", RootAction.MOVE, move("c7", "c8", Map.of("WARRIOR", 1))));

        // 终点变成联盟统治后即可进入
        RootTestSetup.addPieces(e, "c8", 3, 1, 0);
        assertEquals(3, e.rulerOf("c8"));
        assertEquals(RootEngine.ActionResult.SUCCESS,
            e.act("p3", RootAction.MOVE, move("c7", "c8", Map.of("WARRIOR", 1))));
        assertEquals(0, piecesAt(e, "c7", 3, "WARRIOR", null));
        assertEquals(3, piecesAt(e, "c8", 3, "WARRIOR", null));
    }

    @Test
    void 一次行军可搬任意棋子组合且缺省搬全部士兵() {
        RootEngine e = dayOf(1); // 猫
        RootTestSetup.addPieces(e, "c1", 1, 2, 1);
        RootTestSetup.addBuilding(e, "c1", 1, "WORKSHOP");
        assertEquals(RootEngine.ActionResult.SUCCESS,
            e.act("p1", RootAction.MOVE, move("c1", "c2",
                Map.of("WARRIOR", 2, "TOKEN", 1, "BUILDING:WORKSHOP", 1))));
        assertEquals(1, piecesAt(e, "c1", 1, "WARRIOR", null));
        assertEquals(0, piecesAt(e, "c1", 1, "TOKEN", null));
        assertEquals(0, piecesAt(e, "c1", 1, "BUILDING", "WORKSHOP"));
        assertEquals(3, piecesAt(e, "c2", 1, "WARRIOR", null)); // 起点 c2 原有 1 名
        assertEquals(1, piecesAt(e, "c2", 1, "TOKEN", null));
        assertEquals(1, piecesAt(e, "c2", 1, "BUILDING", "WORKSHOP"));

        // 不传 pieces 保持兼容：默认把起点全部士兵搬回
        assertEquals(RootEngine.ActionResult.SUCCESS,
            e.act("p1", RootAction.MOVE, move("c2", "c1", Map.of())));
        assertEquals(4, piecesAt(e, "c1", 1, "WARRIOR", null));
        assertEquals(0, piecesAt(e, "c2", 1, "WARRIOR", null));
    }

    @Test
    void 联盟进入三名敌兵清空地须支付民意牌() {
        RootEngine e = dayOf(3); // 联盟
        // c11 联盟 2 兵压过猫 1 兵；相邻 c7 放 4 名猫兵触发戒严
        RootTestSetup.addPieces(e, "c11", 3, 2, 0);
        RootTestSetup.addPieces(e, "c7", 1, 3, 0);
        assertEquals(3, e.rulerOf("c11"));
        assertEquals(4, piecesAt(e, "c7", 1, "WARRIOR", null));
        RootEngine.ActionParams params = move("c11", "c7", Map.of("WARRIOR", 1));
        RootTestSetup.clearSupporters(e, 3);
        assertEquals(0, snapshot(e).players().get(2).supporterCount());

        assertEquals(RootEngine.ActionResult.NO_SUPPORTER, e.act("p3", RootAction.MOVE, params));
        assertEquals(0, snapshot(e).players().get(2).supporterCount());

        // 补足民意牌后进入成功，并优先扣目标花色（c7 为狐）匹配的牌
        RootTestSetup.addSupporter(e, 3, "card-anvil");
        assertEquals(RootEngine.ActionResult.SUCCESS, e.act("p3", RootAction.MOVE, params));
        assertEquals(0, snapshot(e).players().get(2).supporterCount());
        assertEquals(1, piecesAt(e, "c7", 3, "WARRIOR", null));
        RootSnapshotVO.EventVO martial = snapshot(e).events().stream()
            .filter(ev -> ev.code().equals("MARTIAL_LAW")).findFirst().orElse(null);
        assertNotNull(martial);
        assertEquals(Boolean.TRUE, martial.data().get("martialLaw"));
        assertEquals("铁砧", martial.data().get("martialLawCard"));
    }

    @Test
    void 游侠以自身棋子满足行军控制条件() {
        RootEngine e = dayOf(4); // 游侠在 c10 起手
        assertTrue(piecesAt(e, "c10", 4, "WARRIOR", null) > 0);
        assertEquals(RootEngine.ActionResult.SUCCESS,
            e.act("p4", RootAction.MOVE, move("c10", "c11", Map.of("WARRIOR", 1))));
        assertEquals(0, piecesAt(e, "c10", 4, "WARRIOR", null));
        assertEquals(1, piecesAt(e, "c11", 4, "WARRIOR", null));
    }
}
