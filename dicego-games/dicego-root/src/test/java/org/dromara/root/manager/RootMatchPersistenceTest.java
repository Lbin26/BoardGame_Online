package org.dromara.root.manager;

import org.dromara.root.engine.RootEngine;
import org.dromara.root.engine.RootTestSetup;
import org.dromara.root.service.RootActionLogBO;
import org.dromara.root.service.RootMatchRecorder;
import org.dromara.root.service.RootPlayerRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 茂林源记落库接线测试：派系入座、开局座位快照、matchId 回填、
 * 同一 user_id 多开降级哨兵、落库异常不影响对局。
 */
class RootMatchPersistenceTest {

    private static class FakeRecorder implements RootMatchRecorder {
        final List<RootPlayerRef> startedRefs = new ArrayList<>();
        Long adoptedMatchId = 9001L;

        @Override
        public void onStart(RootRoom room, long seed, int playerCount, List<RootPlayerRef> players) {
            startedRefs.addAll(players);
            room.adoptMatchId(adoptedMatchId);
        }

        @Override
        public void onAction(RootRoom room, RootActionLogBO log) {
        }

        @Override
        public void onFinish(RootRoom room, List<RootEngine.Ranking> rankings) {
        }
    }

    private static RootRoom room(FakeRecorder recorder) {
        RootRoom room = new RootRoom("R1", "p1", 4, recorder);
        room.takeSeat("p1", "MARQUISE");
        room.takeSeat("p2", "EYRIE");
        return room;
    }

    @Test
    void 派系入座与重复派系拒绝() {
        RootRoom room = new RootRoom("R1", "p1", 4, new FakeRecorder());
        assertEquals(RootRoom.SeatResult.SUCCESS, room.takeSeat("p1", "MARQUISE"));
        assertEquals(RootRoom.SeatResult.SUCCESS, room.takeSeat("p2", "EYRIE"));
        assertEquals(RootRoom.SeatResult.SEAT_TAKEN, room.takeSeat("p3", "MARQUISE"));
        assertEquals(RootRoom.SeatResult.INVALID_FACTION, room.takeSeat("p4", "UNKNOWN"));
    }

    @Test
    void 开局写座位快照并回填matchId() {
        FakeRecorder recorder = new FakeRecorder();
        RootRoom room = room(recorder);
        room.bindUser("p1", 1001L);

        assertEquals(RootRoom.StartResult.SUCCESS, room.startGame("p1"));
        assertEquals(2, recorder.startedRefs.size());
        assertEquals(9001L, room.getMatchId());
        assertEquals(1001L, recorder.startedRefs.get(0).userId());
        assertEquals(-2L, recorder.startedRefs.get(1).userId());
        assertEquals("MARQUISE", recorder.startedRefs.get(0).factionCode());
        assertEquals("EYRIE", recorder.startedRefs.get(1).factionCode());
    }

    @Test
    void 非房主不能开局() {
        RootRoom room = room(new FakeRecorder());
        assertEquals(RootRoom.StartResult.NOT_HOST, room.startGame("p2"));
    }

    @Test
    void 稀疏入座开局保留真实座位与派系() {
        RootRoom room = new RootRoom("R1", "p1", 4, new FakeRecorder());
        assertEquals(RootRoom.SeatResult.SUCCESS, room.takeSeat("p1", "MARQUISE"));
        assertEquals(RootRoom.SeatResult.SUCCESS, room.takeSeat("p3", "ALLIANCE"));

        assertEquals(RootRoom.StartResult.SUCCESS, room.startGame("p1"));
        RootEngine engine = room.getEngine();
        RootTestSetup.complete(engine, room.seatMap());
        // 入座 1、3 号位：引擎里必须仍是座位 1（猫）、3（联盟），而非被压成 1、2
        var players = room.snapshot("p1").players();
        assertEquals(2, players.size());
        assertEquals(1, players.get(0).seatNo());
        assertEquals("MARQUISE", players.get(0).factionCode());
        assertEquals(3, players.get(1).seatNo());
        assertEquals("ALLIANCE", players.get(1).factionCode());
        assertEquals(1, engine.currentSeatNo());
        assertEquals(RootEngine.ActionResult.NOT_YOUR_TURN, engine.act("p3", org.dromara.root.enums.RootAction.GATHER,
            RootEngine.ActionParams.NONE));
        // 黎明自动推进无需确认；结束回合后仅确认夜晚一次即切到下一位
        assertTrue(engine.endTurn("p1"));
        assertEquals(RootEngine.ConfirmResult.SUCCESS, engine.confirmStep("p1"));
        assertEquals(RootEngine.ConfirmResult.SUCCESS, engine.confirmStep("p3"));
        assertEquals(3, engine.currentSeatNo());
        assertEquals(RootEngine.ActionResult.SUCCESS, engine.act("p3", org.dromara.root.enums.RootAction.PLACE,
            new RootEngine.ActionParams(null, "c1", null, null, 0)));
        assertEquals(RootEngine.ActionResult.SUCCESS, engine.act("p3", org.dromara.root.enums.RootAction.GATHER,
            RootEngine.ActionParams.NONE));
    }

    @Test
    void 同一用户多开多昵称只占一个真实座位() {
        FakeRecorder recorder = new FakeRecorder();
        RootRoom room = room(recorder);
        room.bindUser("p1", 777L);
        room.bindUser("p2", 777L);

        assertEquals(RootRoom.StartResult.SUCCESS, room.startGame("p1"));
        assertEquals(List.of(
            new RootPlayerRef(1, "p1", "MARQUISE", 777L),
            new RootPlayerRef(2, "p2", "EYRIE", -2L)),
            recorder.startedRefs);
    }

    @Test
    void 落库异常不影响对局进行() {
        RootMatchRecorder exploding = new RootMatchRecorder() {
            @Override
            public void onStart(RootRoom room, long seed, int playerCount, List<RootPlayerRef> players) {
                throw new IllegalStateException("db down");
            }

            @Override
            public void onAction(RootRoom room, RootActionLogBO log) {
            }

            @Override
            public void onFinish(RootRoom room, List<RootEngine.Ranking> rankings) {
            }
        };
        RootRoom room = new RootRoom("R1", "p1", 4, exploding);
        room.takeSeat("p1", "MARQUISE");
        room.takeSeat("p2", "EYRIE");

        assertEquals(RootRoom.StartResult.SUCCESS, room.startGame("p1"));
        assertNull(room.getMatchId());
        assertTrue(room.getEngine() != null);
    }
}
