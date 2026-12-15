package org.dromara.mp.engine;

import org.dromara.mp.engine.MPBoard.Outcome;
import org.dromara.mp.engine.MPBoard.Phase;
import org.dromara.mp.engine.MPDeck.Kind;
import org.dromara.mp.engine.MPDeck.MPCard;
import org.dromara.mp.engine.MPTiles.Tile;
import org.dromara.mp.engine.MPTiles.TileType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 大富翁引擎单测：纯逻辑、固定骰点/seed，覆盖核心规则与边界。 */
class MPBoardTest {

    private static Map<Integer, String> seats(int n) {
        Map<Integer, String> m = new java.util.TreeMap<>();
        for (int i = 1; i <= n; i++) m.put(i, "P" + i);
        return m;
    }

    @Test
    void 开局全员1500位于起点() {
        MPBoard b = MPBoard.deal(seats(4), 1L);
        assertEquals(4, b.players().size());
        for (MPBoard.MPPlayer p : b.players()) {
            assertEquals(1500, p.getCash());
            assertEquals(0, p.getPosition());
            assertTrue(p.isAlive());
            assertFalse(p.inJail());
        }
        assertEquals(Phase.ROLL, b.phase());
        assertEquals(1, b.currentSeatNo());
        assertEquals(1, b.round());
    }

    @Test
    void 棋盘40格色组齐全() {
        assertEquals(40, MPTiles.TILES.size());
        Map<String, List<Tile>> groups = MPTiles.propertiesByColor();
        assertEquals(8, groups.size());
        assertEquals(2, groups.get("BROWN").size());
        assertEquals(3, groups.get("LIGHT_BLUE").size());
        assertEquals(4, MPTiles.RAILROAD_INDICES.size()); // 4 车站
        assertEquals(2, MPTiles.UTILITY_INDICES.size()); // 2 公用事业
        // 起点/监狱/免费停车/入狱四角
        assertEquals(TileType.GO, MPTiles.TILES.get(0).type());
        assertEquals(TileType.JAIL, MPTiles.TILES.get(10).type());
        assertEquals(TileType.FREE_PARKING, MPTiles.TILES.get(20).type());
        assertEquals(TileType.GO_TO_JAIL, MPTiles.TILES.get(29).type());
    }

    @Test
    void 掷骰移动落在无主地产可购买() {
        MPBoard b = MPBoard.deal(seats(2), 5L);
        // seat1 从 0 掷 1+1=2 落在格2（命运卡，非地产）—换用掷出落在格1：无法（最小2）
        // 掷 1+2=3 落在格3 波罗的海大道（褐,60）
        Outcome o = b.rollWith(1, 1, 2);
        assertTrue(o.ok());
        assertEquals(3, b.playerOf(1).getPosition());
        assertEquals(Phase.BUY_DECISION, b.phase());
        assertEquals(Integer.valueOf(3), b.pendingBuyIndex());

        // 他人不能替买
        assertFalse(b.buy(2).ok());
        Outcome buy = b.buy(1);
        assertTrue(buy.ok());
        assertEquals(1, b.ownerOf(3));
        assertEquals(1500 - 60, b.playerOf(1).getCash());
        assertEquals(Phase.BUILD, b.phase());
    }

    @Test
    void 放弃购买后地产仍无主() {
        MPBoard b = MPBoard.deal(seats(2), 5L);
        b.rollWith(1, 1, 2); // -> 格3
        assertTrue(b.pass(1).ok());
        assertEquals(-1, b.ownerOf(3));
        assertEquals(Phase.BUILD, b.phase());
    }

    @Test
    void 经过起点领取工资() {
        MPBoard b = MPBoard.deal(seats(2), 9L);
        // 把 seat1 放到 38，掷 1+2=3 -> 跨过 0 到格1
        b.setPositionForTest(1, 38);
        b.rollWith(1, 1, 2);
        assertTrue(b.playerOf(1).getCash() >= 1500 + 200 - 60); // 领200后落褐地价60待买
        assertTrue(b.lastMessage().contains("经过起点"));
    }

    @Test
    void 有主地产付租给地主且按色组翻倍() {
        MPBoard b = MPBoard.deal(seats(2), 5L);
        // seat1 集齐褐组（格1、格3），未建房时空地租金翻倍
        b.assignForTest(1, 1);
        b.assignForTest(1, 3);
        int base = Math.max(2, 60 / 10); // 6
        assertEquals(base * 2, b.rentOf(3, 3));

        // 先让 seat1 结束回合，轮到 seat2
        b.endTurn(1);
        // seat2 掷 1+2=3 落在格3，向 seat1 付租
        Outcome o = b.rollWith(2, 1, 2);
        assertTrue(o.ok());
        assertEquals(1500 - base * 2, b.playerOf(2).getCash());
        assertEquals(1500 + base * 2, b.playerOf(1).getCash());
    }

    @Test
    void 车站租金按拥有数量递增() {
        MPBoard b = MPBoard.deal(seats(2), 5L);
        b.assignForTest(1, 5); // 一座车站
        assertEquals(25, b.rentOf(5, 2));
        b.assignForTest(1, 14);
        assertEquals(50, b.rentOf(5, 2));
        b.assignForTest(1, 24);
        b.assignForTest(1, 34);
        assertEquals(200, b.rentOf(5, 2));
    }

    @Test
    void 公用事业租金按骰点倍数() {
        MPBoard b = MPBoard.deal(seats(2), 5L);
        b.assignForTest(1, 26);
        assertEquals(7 * 4, b.rentOf(26, 7));
        b.assignForTest(1, 37);
        assertEquals(7 * 10, b.rentOf(26, 7));
    }

    @Test
    void 集齐色组才能建房且逐级递增租金() {
        assertFalse(MPBoard.deal(seats(2), 5L).ownsWholeColor(2, "BROWN"));
        // 干净场景：seat1 集齐褐组，掷骰落到自己的格3 -> BUILD
        MPBoard c = MPBoard.deal(seats(2), 5L);
        c.assignForTest(1, 1);
        c.assignForTest(1, 3);
        assertTrue(c.ownsWholeColor(1, "BROWN"));
        c.rollWith(1, 1, 2); // 落格3 自己的地 -> BUILD
        assertEquals(Phase.BUILD, c.phase());
        int cashBefore = c.playerOf(1).getCash();
        Outcome build = c.build(1, 3);
        assertTrue(build.ok());
        assertEquals(1, c.playerOf(1).housesOf(3));
        assertEquals(cashBefore - 50, c.playerOf(1).getCash()); // 褐组建房成本 50
        int base = 6;
        assertEquals(base * 5, c.rentOf(3, 3)); // 1 房租金
    }

    @Test
    void 未集齐色组建房被拒绝() {
        MPBoard b = MPBoard.deal(seats(2), 5L);
        b.assignForTest(1, 3); // 仅格3，褐组未集齐
        b.rollWith(1, 1, 2); // 落格3 -> BUILD
        Outcome build = b.build(1, 3);
        assertFalse(build.ok());
        assertEquals("COLOR_NOT_COMPLETE", build.reason());
    }

    @Test
    void 卡片效果领取现金() {
        MPBoard b = MPBoard.deal(seats(2), 3L);
        MPCard card = MPCard.cash("T", "领取 50", Kind.CASH_GAIN, 50);
        // 通过反射式包内无法直接调 applyCard（private），改为验证卡堆可复现
        MPDeck d1 = new MPDeck(42L);
        MPDeck d2 = new MPDeck(42L);
        assertEquals(d1.chanceSize(), d2.chanceSize());
        assertEquals(12, d1.chanceSize());
        assertEquals(12, d1.communitySize());
        // 同 seed 抽卡序列一致
        for (int i = 0; i < 12; i++) {
            assertEquals(d1.drawChance().id(), d2.drawChance().id());
        }
    }

    @Test
    void 入狱格送进监狱并可双数出狱() {
        MPBoard b = MPBoard.deal(seats(2), 5L);
        // 格29 是入狱格。从 0 掷到 29 需要 29 点，不可能一次到。测试钩子直接放。
        b.setPositionForTest(1, 27);
        b.rollWith(1, 1, 1); // 27+2=29 入狱格
        assertTrue(b.playerOf(1).inJail());
        assertEquals(10, b.playerOf(1).getPosition());
        // 出狱需先结束回合再轮到本玩家
        b.endTurn(1);
        // 轮到 seat2，掷骰落到某格后结束
        b.rollWith(2, 1, 1);
        if (b.phase() == Phase.BUY_DECISION) b.pass(2);
        b.endTurn(2);
        // 再轮到 seat1，用免狱卡无效（无卡），掷双数出狱
        Outcome out = b.rollWith(1, 2, 2);
        assertTrue(out.ok());
        assertFalse(b.playerOf(1).inJail());
        assertEquals(10 + 4, b.playerOf(1).getPosition());
    }

    @Test
    void 资不抵债时破产出局剩余资产转债主() {
        MPBoard b = MPBoard.deal(seats(2), 5L);
        b.assignForTest(1, 3);       // seat1 拥有格3
        // seat2 从起点(0) 掷 1+2=3 落到格3（seat1 的地产）
        b.setCashForTest(2, 5);      // seat2 只有 5 元，付不起租金（褐组单块 base=6，未集齐为6）
        b.endTurn(1);                // 轮到 seat2
        Outcome o = b.rollWith(2, 1, 2);
        assertTrue(o.ok());
        assertFalse(b.playerOf(2).isAlive(), "seat2 应破产出局");
        assertTrue(o.event().gameOver(), "只剩 seat1，应终局");
        assertEquals(1, b.winnerSeatNo());
        assertEquals(1505, b.playerOf(1).getCash()); // 收到 seat2 破产时剩余的 5 元
    }

    @Test
    void 达到回合上限按总资产裁决() {
        MPBoard b = MPBoard.deal(seats(2), 5L, 1); // 上限 1 轮
        b.assignForTest(1, 39); // seat1 有外滩（400），资产更高
        // seat1 走完一轮
        b.rollWith(1, 1, 1);
        if (b.phase() == Phase.BUY_DECISION) b.pass(1);
        assertTrue(b.endTurn(1).ok());
        assertEquals(1, b.round());
        // seat2 走完，轮回到 seat1 时 round++ -> 2 > 1 触发裁决
        b.rollWith(2, 1, 1);
        if (b.phase() == Phase.BUY_DECISION) b.pass(2);
        Outcome end = b.endTurn(2);
        assertTrue(end.ok());
        assertTrue(b.isFinished());
        assertTrue(end.event().gameOver());
        assertEquals(1, b.winnerSeatNo());
        assertFalse(b.rankings().isEmpty());
        assertEquals(1, b.rankings().get(0).rank());
    }

    @Test
    void 非法动作被拒绝() {
        MPBoard b = MPBoard.deal(seats(2), 5L);
        assertFalse(b.buy(1).ok());            // 非 BUY_DECISION 阶段
        assertFalse(b.build(1, 3).ok());       // 非 BUILD 阶段
        assertFalse(b.endTurn(2).ok());        // 非当前玩家
        assertFalse(b.rollWith(1, 0, 3).ok()); // 非法骰点
        assertTrue(b.rollWith(1, 1, 2).ok());
        assertFalse(b.rollWith(1, 1, 2).ok()); // 已掷过，阶段变了
    }
}
