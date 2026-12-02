package org.dromara.ludo.engine;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 规则引擎单测：起飞需 6、移动、撞子回机场、安全格不撞、连续 3 次 6 作废、
 * 终点需精确点数、4 枚棋子完成即胜负判定。骰面全部由测试注入，结果确定。
 */
class LudoBoardTest {

    private static final List<Integer> TWO_SEATS = List.of(1, 2);

    /** 先吐出 head 中的骰面，之后固定返回 fallback；所有值都在 1-6 内 */
    private static final class Dice implements IntSupplier {
        private final ArrayDeque<Integer> head = new ArrayDeque<>();
        private final int fallback;

        Dice(int fallback, int... head) {
            this.fallback = fallback;
            for (int value : head) this.head.add(value);
        }

        @Override
        public int getAsInt() {
            return head.isEmpty() ? fallback : head.poll();
        }
    }

    private static LudoBoard board(IntSupplier dice) {
        return new LudoBoard(TWO_SEATS, dice);
    }

    /** 掷骰并选中指定棋子；断言该动作确实进入选棋阶段并成功 */
    private static LudoBoard.Outcome rollAndSelect(LudoBoard board, int seat, int pieceId) {
        LudoBoard.Outcome roll = board.roll();
        assertTrue(roll.ok(), roll.event());
        assertEquals(LudoBoard.Phase.AWAIT_MOVE, board.phase(), "应进入选棋阶段: " + roll.event());
        LudoBoard.Outcome move = board.selectPiece(seat, pieceId);
        assertTrue(move.ok(), move.event());
        return move;
    }

    /** 一直给指定座位掷骰/选棋，直到该棋子达到目标进度；另一座位拿 1 点会自动跳过 */
    private static void driveTo(LudoBoard board, int seat, int pieceId, int targetProgress) {
        for (int guard = 0; board.piece(seat, pieceId).progress() < targetProgress; guard++) {
            assertTrue(guard < 3000, "推进步数异常");
            LudoBoard.Outcome roll = board.roll();
            assertTrue(roll.ok(), roll.event());
            if (board.phase() == LudoBoard.Phase.AWAIT_MOVE) {
                LudoBoard.Outcome move = board.selectPiece(seat, pieceId);
                assertTrue(move.ok(), move.event());
            }
        }
    }

    /** 掷到指定座位进入选棋阶段（其他座位在 1 点下自动跳过） */
    private static void rollUntilMovePhase(LudoBoard board, int seat) {
        for (int i = 0; i < 8; i++) {
            if (board.currentSeatNo() == seat && board.phase() == LudoBoard.Phase.AWAIT_MOVE) return;
            LudoBoard.Outcome roll = board.roll();
            assertTrue(roll.ok(), roll.event());
        }
        fail("座位 " + seat + " 未进入选棋阶段");
    }

    @Test
    void 起飞需掷出六_非六且无机在场时跳过回合() {
        LudoBoard board = board(new Dice(1, 1, 1, 6));

        LudoBoard.Outcome skipped = board.roll();
        assertTrue(skipped.ok());
        assertTrue(skipped.skipped());
        assertEquals(LudoBoard.PieceState.AT_BASE, board.piece(1, 0).state());
        assertEquals(2, board.currentSeatNo());

        board.roll(); // 座位 2 同样是 1 点且无机在场，跳过
        assertEquals(1, board.currentSeatNo());

        LudoBoard.Outcome six = board.roll();
        assertEquals(6, six.dice());
        assertEquals(LudoBoard.Phase.AWAIT_MOVE, board.phase());
        LudoBoard.Outcome takeoff = board.selectPiece(1, 0);
        assertTrue(takeoff.ok(), takeoff.event());
        assertTrue(takeoff.extraRoll());
        assertEquals(LudoBoard.PieceState.ON_TRACK, board.piece(1, 0).state());
        assertEquals(0, board.piece(1, 0).progress());
        assertEquals(LudoBoard.startCell(1), board.piece(1, 0).trackPos());
        assertEquals(1, board.currentSeatNo()); // 掷 6 后原玩家继续掷

        // 机场里的其余棋子仍不能靠非 6 点起飞
        LudoBoard.Outcome one = board.roll();
        assertEquals(LudoBoard.Phase.AWAIT_MOVE, board.phase());
        assertEquals(1, one.dice());
        LudoBoard.Outcome rejected = board.selectPiece(1, 1);
        assertFalse(rejected.ok());
        assertEquals("BASE_NEEDS_SIX", rejected.reason());
        assertEquals(LudoBoard.PieceState.AT_BASE, board.piece(1, 1).state());
    }

    @Test
    void 选棋按点数沿跑道前进并换人() {
        LudoBoard board = board(new Dice(2, 6, 1));

        rollAndSelect(board, 1, 0); // 6 点起飞到起点格 0
        LudoBoard.Outcome step1 = rollAndSelect(board, 1, 0); // 再掷 1 点走到 1 格
        assertEquals(1, board.piece(1, 0).progress());
        assertEquals(1, board.piece(1, 0).trackPos());
        assertFalse(step1.extraRoll());
        assertEquals(2, board.currentSeatNo());

        board.roll(); // 座位 2 掷 2 点，无机在场跳过
        assertEquals(1, board.currentSeatNo());

        rollAndSelect(board, 1, 0); // 前进 2 格
        assertEquals(3, board.piece(1, 0).progress());
        assertEquals(3, board.piece(1, 0).trackPos());
        assertEquals("red", LudoBoard.colorOf(1));
        assertEquals("yellow", LudoBoard.colorOf(2));
    }

    @Test
    void 落在对手棋子所在格则撞回机场() {
        LudoBoard board = board(new Dice(1, 6, 6, 1, 6, 1, 6, 1));

        rollAndSelect(board, 1, 0); // 座位 1 起飞，起点格 0
        rollAndSelect(board, 1, 0); // 走到跑道 6
        rollAndSelect(board, 1, 0); // 走到跑道 7，换座位 2

        rollAndSelect(board, 2, 0); // 座位 2 起飞，起点格 13
        rollAndSelect(board, 2, 0); // 走到跑道 14（非安全格），换座位 1

        rollAndSelect(board, 1, 0); // 座位 1 走到跑道 13（安全格）
        assertEquals(LudoBoard.PieceState.ON_TRACK, board.piece(2, 0).state());

        LudoBoard.Outcome capture = rollAndSelect(board, 1, 0); // 落到 14，撞子
        assertEquals(14, board.piece(1, 0).trackPos());
        assertEquals(LudoBoard.PieceState.AT_BASE, board.piece(2, 0).state());
        assertEquals(-1, board.piece(2, 0).progress());
        assertEquals(1, capture.captures().size());
        assertEquals(2, capture.captures().get(0).seatNo());
        assertEquals(14, capture.captures().get(0).trackPos());
        assertTrue(capture.event().contains("撞回"));
    }

    @Test
    void 四种起点格是安全格_连续三次六本回合作废() {
        assertTrue(LudoBoard.isSafeCell(0));
        assertTrue(LudoBoard.isSafeCell(13));
        assertTrue(LudoBoard.isSafeCell(26));
        assertTrue(LudoBoard.isSafeCell(39));
        assertFalse(LudoBoard.isSafeCell(14));

        LudoBoard board = board(new Dice(1, 6, 6, 1, 6, 6, 6, 6));

        rollAndSelect(board, 1, 0); // 起点格 0
        rollAndSelect(board, 1, 0); // 跑道 6
        rollAndSelect(board, 1, 0); // 跑道 7

        rollAndSelect(board, 2, 0); // 座位 2 起飞，安全格 13
        rollAndSelect(board, 2, 1); // 另一枚也起飞到 13
        LudoBoard.Outcome voided = board.roll(); // 第三次 6：作废换人
        assertTrue(voided.ok());
        assertTrue(voided.skipped());
        assertEquals(0, board.consecutiveSixes());
        assertEquals(1, board.currentSeatNo());

        LudoBoard.Outcome safeLanding = rollAndSelect(board, 1, 0); // 落到安全格 13
        assertEquals(13, board.piece(1, 0).trackPos());
        assertTrue(safeLanding.captures().isEmpty());
        assertEquals(LudoBoard.PieceState.ON_TRACK, board.piece(2, 0).state());
        assertEquals(LudoBoard.PieceState.ON_TRACK, board.piece(2, 1).state());
        assertEquals(13, board.piece(2, 0).trackPos());
    }

    @Test
    void 走满五十二步进终点航道_需精确点数到五() {
        LudoBoard board = board(new Dice(1, 6));
        rollAndSelect(board, 1, 0); // 起飞
        driveTo(board, 1, 0, 52);
        assertEquals(LudoBoard.PieceState.ON_TRACK, board.piece(1, 0).state());
        assertEquals(0, board.piece(1, 0).homePos());
        assertEquals(-1, board.piece(1, 0).trackPos());

        driveTo(board, 1, 0, LudoBoard.FINISH_PROGRESS);
        assertEquals(LudoBoard.PieceState.FINISHED, board.piece(1, 0).state());
        assertEquals(LudoBoard.HOME_LANE_LAST, board.piece(1, 0).homePos());
        assertEquals(LudoBoard.FINISH_PROGRESS, board.piece(1, 0).progress());
        assertFalse(board.isFinished()); // 只完成 1 枚，对局继续
        assertNull(board.winnerSeatNo()); // 尚未有人集齐 4 枚，排名只是临时排序

        // 超过终点不可移动：另有一枚在场棋子可动，才有机会尝试选这枚超点的棋子
        LudoBoard overflow = board(new Dice(2, 6, 6));
        rollAndSelect(overflow, 1, 0); // 0 号起飞
        rollAndSelect(overflow, 1, 1); // 1 号起飞
        driveTo(overflow, 1, 0, 56);
        assertEquals(4, overflow.piece(1, 0).homePos());
        rollUntilMovePhase(overflow, 1); // 2 点：0 号 56+2=58 超过终点，1 号可动
        LudoBoard.Outcome rejected = overflow.selectPiece(1, 0);
        assertFalse(rejected.ok());
        assertEquals("EXCEED_FINISH", rejected.reason());
        assertEquals(56, overflow.piece(1, 0).progress());
        assertEquals(LudoBoard.PieceState.ON_TRACK, overflow.piece(1, 0).state());
        assertTrue(overflow.selectPiece(1, 1).ok());
    }

    @Test
    void 四枚棋子全部到终点即获胜并给出名次() {
        // 骰面策略：座位 1 有棋子未起飞时给 6，其余给 1；座位 2 始终给 1（自动跳过）。
        // IntSupplier 通过持有者捕获 board，避免循环依赖。
        LudoBoard[] holder = new LudoBoard[1];
        holder[0] = new LudoBoard(TWO_SEATS, () -> {
            LudoBoard current = holder[0];
            if (current.currentSeatNo() != 1) return 1;
            for (int i = 0; i < LudoBoard.PIECES_PER_PLAYER; i++) {
                if (current.piece(1, i).state() == LudoBoard.PieceState.AT_BASE) return 6;
            }
            return 1;
        });
        LudoBoard finalBoard = holder[0];

        for (int guard = 0; !finalBoard.isFinished(); guard++) {
            assertTrue(guard < 5000, "对局未能正常结束");
            LudoBoard.Outcome roll = finalBoard.roll();
            assertTrue(roll.ok(), roll.event());
            if (finalBoard.phase() != LudoBoard.Phase.AWAIT_MOVE) continue;
            int chosen = -1;
            for (int i = 0; i < LudoBoard.PIECES_PER_PLAYER; i++) {
                LudoBoard.Piece p = finalBoard.piece(1, i);
                if (p.state() == LudoBoard.PieceState.FINISHED) continue;
                if (p.progress() + finalBoard.dice() > LudoBoard.FINISH_PROGRESS) continue;
                if (chosen < 0 || p.progress() < finalBoard.piece(1, chosen).progress()) chosen = i;
            }
            assertTrue(chosen >= 0, "无可移动棋子: " + roll.event());
            LudoBoard.Outcome move = finalBoard.selectPiece(1, chosen);
            assertTrue(move.ok(), move.event());
        }

        assertTrue(finalBoard.isFinished());
        assertEquals(LudoBoard.Phase.FINISHED, finalBoard.phase());
        assertEquals(Integer.valueOf(1), finalBoard.winnerSeatNo());
        assertEquals(4, finalBoard.piecesOf(1).stream()
            .filter(p -> p.state() == LudoBoard.PieceState.FINISHED).count());
        List<LudoBoard.Rank> ranks = finalBoard.rankings();
        assertEquals(2, ranks.size());
        assertEquals(1, ranks.get(0).seatNo());
        assertEquals(4, ranks.get(0).finishedCount());
        assertEquals(1, ranks.get(0).rank());
        assertEquals(2, ranks.get(1).seatNo());
        assertEquals(2, ranks.get(1).rank());
        assertNotNull(finalBoard.lastEvent());
    }
}
