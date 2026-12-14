package org.dromara.root.engine;

import org.dromara.root.domain.vo.RootSnapshotVO;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 单测辅助：按服务端 SETUP 阶段把一局布置完成 */
public final class RootTestSetup {

    private RootTestSetup() {
    }

    public static Map<Integer, String> seats(String... names) {
        Map<Integer, String> map = new LinkedHashMap<>();
        for (int i = 0; i < names.length; i++) map.put(i + 1, names[i]);
        return map;
    }

    public static void complete(RootEngine engine, Map<Integer, String> seats) {
        int guard = 0;
        while (engine.phase() == RootEngine.Phase.SETUP && guard++ < 30) {
            RootEngine.SetupStage stage = engine.setupStage();
            switch (stage) {
                case CAT_KEEP -> assertOk(engine.setupChoice(seats.get(1),
                    new RootEngine.SetupChoice("c1", null, null, null, List.of())));
                case CAT_BUILDINGS -> {
                    RootSnapshotVO.SetupVO setup = engine.snapshot(null, n -> true, n -> false).setup();
                    assertOk(engine.setupChoice(seats.get(1), new RootEngine.SetupChoice(
                        setup.clearings().get(0), setup.buildings().get(0), null, null, List.of())));
                }
                case EYRIE_NEST -> assertOk(engine.setupChoice(seats.get(2),
                    new RootEngine.SetupChoice("c12", null, null, null, List.of())));
                case EYRIE_LEADER -> assertOk(engine.setupChoice(seats.get(2),
                    new RootEngine.SetupChoice(null, null, "DESPOT", null, List.of())));
                case VAGABOND_IDENTITY -> assertOk(engine.setupChoice(seats.get(4),
                    new RootEngine.SetupChoice(null, null, null, "THIEF", List.of())));
                case VAGABOND_PLACE -> assertOk(engine.setupChoice(seats.get(4),
                    new RootEngine.SetupChoice("c10", null, null, null, List.of())));
                default -> throw new IllegalStateException("自动阶段未推进: " + stage);
            }
        }
        if (engine.phase() != RootEngine.Phase.TURN) {
            throw new IllegalStateException("布置未完成: " + engine.setupStage());
        }
    }

    /** 测试用：直接改写某玩家手牌，验证战斗牌自动触发 */
    @SuppressWarnings("unchecked")
    public static void setHand(RootEngine engine, int seatNo, RootEngine.Card... cards) {
        try {
            Field f = RootEngine.class.getDeclaredField("players");
            f.setAccessible(true);
            Map<Integer, RootEngine.Player> players = (Map<Integer, RootEngine.Player>) f.get(engine);
            Field h = RootEngine.Player.class.getDeclaredField("hand");
            h.setAccessible(true);
            List<RootEngine.Card> hand = (List<RootEngine.Card>) h.get(players.get(seatNo));
            hand.clear();
            hand.addAll(List.of(cards));
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** 测试用：直接往棋盘加棋子，便于构造森林联盟/游侠防守场景 */
    @SuppressWarnings("unchecked")
    public static void addPieces(RootEngine engine, String clearingId, int seatNo, int warriors, int tokens) {
        try {
            Field bf = RootEngine.class.getDeclaredField("board");
            bf.setAccessible(true);
            Map<String, Map<Integer, RootEngine.PieceStack>> board =
                (Map<String, Map<Integer, RootEngine.PieceStack>>) bf.get(engine);
            RootEngine.PieceStack s = board.computeIfAbsent(clearingId, k -> new LinkedHashMap<>())
                .computeIfAbsent(seatNo, k -> new RootEngine.PieceStack());
            s.warriors += warriors;
            s.tokens += tokens;
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** 测试用：往清空地加指定子类型的建筑 */
    @SuppressWarnings("unchecked")
    public static void addBuilding(RootEngine engine, String clearingId, int seatNo, String type) {
        try {
            Field bf = RootEngine.class.getDeclaredField("board");
            bf.setAccessible(true);
            Map<String, Map<Integer, RootEngine.PieceStack>> board =
                (Map<String, Map<Integer, RootEngine.PieceStack>>) bf.get(engine);
            RootEngine.PieceStack s = board.computeIfAbsent(clearingId, k -> new LinkedHashMap<>())
                .computeIfAbsent(seatNo, k -> new RootEngine.PieceStack());
            s.addBuilding(type);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** 测试用：清空联盟的民意牌堆，验证戒严拒绝 */
    @SuppressWarnings("unchecked")
    public static void clearSupporters(RootEngine engine, int seatNo) {
        try {
            Field pf = RootEngine.class.getDeclaredField("players");
            pf.setAccessible(true);
            Map<Integer, RootEngine.Player> players = (Map<Integer, RootEngine.Player>) pf.get(engine);
            Field sf = RootEngine.Player.class.getDeclaredField("supporters");
            sf.setAccessible(true);
            ((List<RootEngine.Card>) sf.get(players.get(seatNo))).clear();
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** 测试用：往联盟的民意牌堆加入指定牌 */
    @SuppressWarnings("unchecked")
    public static void addSupporter(RootEngine engine, int seatNo, String cardKey) {
        try {
            Field pf = RootEngine.class.getDeclaredField("players");
            pf.setAccessible(true);
            Map<Integer, RootEngine.Player> players = (Map<Integer, RootEngine.Player>) pf.get(engine);
            Field sf = RootEngine.Player.class.getDeclaredField("supporters");
            sf.setAccessible(true);
            List<RootEngine.Card> supporters = (List<RootEngine.Card>) sf.get(players.get(seatNo));
            supporters.add(card(cardKey));
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** 测试用：直接设置游侠物品数量 */
    @SuppressWarnings("unchecked")
    public static void setItems(RootEngine engine, int seatNo, int count) {
        try {
            Field pf = RootEngine.class.getDeclaredField("players");
            pf.setAccessible(true);
            Map<Integer, RootEngine.Player> players = (Map<Integer, RootEngine.Player>) pf.get(engine);
            RootEngine.Player p = players.get(seatNo);
            Field items = RootEngine.Player.class.getDeclaredField("items");
            items.setAccessible(true);
            items.setInt(p, count);
            Field keys = RootEngine.Player.class.getDeclaredField("itemKeys");
            keys.setAccessible(true);
            List<String> list = (List<String>) keys.get(p);
            list.clear();
            for (int i = 0; i < count; i++) list.add("item-" + i);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** 测试用：读取玩家物品数 */
    @SuppressWarnings("unchecked")
    public static int itemCount(RootEngine engine, int seatNo) {
        try {
            Field pf = RootEngine.class.getDeclaredField("players");
            pf.setAccessible(true);
            Map<Integer, RootEngine.Player> players = (Map<Integer, RootEngine.Player>) pf.get(engine);
            return players.get(seatNo).itemKeys().size();
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** 测试用：造一张指定定义的牌 */
    public static RootEngine.Card card(String key) {
        RootCardCatalog.CardDef def = RootCardCatalog.byKey(key);
        if (def == null) throw new IllegalArgumentException(key);
        return new RootEngine.Card(def);
    }

    private static void assertOk(RootEngine.SetupResult result) {
        if (result != RootEngine.SetupResult.SUCCESS) {
            throw new IllegalStateException("布置失败: " + result);
        }
    }
}
