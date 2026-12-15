package org.dromara.mp.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 大富翁棋盘静态数据：40 格标准布局（中文地名），纯数据无状态。
 *
 * <p>色组 8 组共 22 块地产（褐/浅蓝/粉/橙/红/黄/绿 各 3、深蓝 2），
 * 4 座车站、2 个公用事业、3 机会、3 命运、2 税格，4 个角（起点/监狱探监/免费停车/入狱）。
 */
public final class MPTiles {

    private MPTiles() {
    }

    public enum TileType {
        GO, PROPERTY, RAILROAD, UTILITY, CHANCE, COMMUNITY, TAX, JAIL, FREE_PARKING, GO_TO_JAIL
    }

    /** 格子定义：index 0..39，price/buildCost 仅地产类有效（其余为 0）。 */
    public record Tile(int index, String name, TileType type, String colorGroup,
                       int price, int buildCost) {
        public boolean isPurchasable() {
            return type == TileType.PROPERTY || type == TileType.RAILROAD || type == TileType.UTILITY;
        }

        public boolean isBuildable() {
            return type == TileType.PROPERTY;
        }
    }

    /** 色组建房成本。 */
    public static final Map<String, Integer> COLOR_BUILD_COST = Map.of(
        "BROWN", 50, "LIGHT_BLUE", 50, "PINK", 100, "ORANGE", 100,
        "RED", 150, "YELLOW", 150, "GREEN", 200, "DARK_BLUE", 200
    );

    /** 经典起始现金。 */
    public static final int START_CASH = 1500;
    /** 经过/停留起点的工资。 */
    public static final int GO_SALARY = 200;
    /** 入狱保释金。 */
    public static final int JAIL_FINE = 50;
    /** 到达免费停车可领取的金额（基础版简化：固定 100）。 */
    public static final int FREE_PARKING_BONUS = 100;
    /** 蹲狱最多 3 回合，第 3 次强制付保释金出狱。 */
    public static final int MAX_JAIL_TURNS = 3;

    public static final List<Tile> TILES = build();

    /** 车站格 index 集合。 */
    public static final List<Integer> RAILROAD_INDICES = List.of(5, 14, 24, 34);
    /** 公用事业格 index 集合。 */
    public static final List<Integer> UTILITY_INDICES = List.of(26, 37);

    private static List<Tile> build() {
        List<Tile> t = new ArrayList<>(40);
        t.add(go(0, "起点"));
        t.add(prop(1, "地中海大道", "BROWN", 60));
        t.add(card(2, "命运", TileType.COMMUNITY));
        t.add(prop(3, "波罗的海大道", "BROWN", 60));
        t.add(tax(4, "所得税", 200));
        t.add(rail(5, "东方车站"));
        t.add(prop(6, "东方大道", "LIGHT_BLUE", 100));
        t.add(card(7, "机会", TileType.CHANCE));
        t.add(prop(8, "西方大道", "LIGHT_BLUE", 100));
        t.add(prop(9, "北方大道", "LIGHT_BLUE", 120));
        t.add(jail(10, "监狱·探监"));
        t.add(prop(11, "春熙路", "PINK", 140));
        t.add(prop(12, "解放路", "PINK", 140));
        t.add(prop(13, "中山路", "PINK", 160));
        t.add(rail(14, "南方车站"));
        t.add(prop(15, "长江路", "ORANGE", 180));
        t.add(card(16, "命运", TileType.COMMUNITY));
        t.add(prop(17, "黄河路", "ORANGE", 180));
        t.add(prop(18, "珠江路", "ORANGE", 200));
        t.add(prop(19, "北京路", "RED", 220));
        t.add(free(20, "免费停车"));
        t.add(prop(21, "上海路", "RED", 220));
        t.add(card(22, "机会", TileType.CHANCE));
        t.add(prop(23, "广州路", "RED", 240));
        t.add(rail(24, "西方车站"));
        t.add(prop(25, "深圳路", "YELLOW", 260));
        t.add(util(26, "电力公司"));
        t.add(prop(27, "杭州路", "YELLOW", 260));
        t.add(prop(28, "南京路", "YELLOW", 280));
        t.add(goToJail(29, "入狱"));
        t.add(prop(30, "武汉路", "GREEN", 300));
        t.add(prop(31, "成都路", "GREEN", 300));
        t.add(card(32, "命运", TileType.COMMUNITY));
        t.add(prop(33, "重庆路", "GREEN", 320));
        t.add(rail(34, "北方车站"));
        t.add(card(35, "机会", TileType.CHANCE));
        t.add(prop(36, "王府井", "DARK_BLUE", 350));
        t.add(util(37, "自来水厂"));
        t.add(tax(38, "奢侈品税", 100));
        t.add(prop(39, "外滩", "DARK_BLUE", 400));
        if (t.size() != 40) throw new IllegalStateException("棋盘必须 40 格，实际 " + t.size());
        return List.copyOf(t);
    }

    /** 按色组汇总地产格（用于集齐判定）。 */
    public static Map<String, List<Tile>> propertiesByColor() {
        Map<String, List<Tile>> map = new LinkedHashMap<>();
        for (Tile tile : TILES) {
            if (tile.type() == TileType.PROPERTY) {
                map.computeIfAbsent(tile.colorGroup(), k -> new ArrayList<>()).add(tile);
            }
        }
        return map;
    }

    private static Tile go(int i, String n) { return new Tile(i, n, TileType.GO, "", 0, 0); }
    private static Tile jail(int i, String n) { return new Tile(i, n, TileType.JAIL, "", 0, 0); }
    private static Tile free(int i, String n) { return new Tile(i, n, TileType.FREE_PARKING, "", 0, 0); }
    private static Tile goToJail(int i, String n) { return new Tile(i, n, TileType.GO_TO_JAIL, "", 0, 0); }
    private static Tile tax(int i, String n, int amount) { return new Tile(i, n, TileType.TAX, "", amount, 0); }
    private static Tile card(int i, String n, TileType type) { return new Tile(i, n, type, "", 0, 0); }
    private static Tile rail(int i, String n) { return new Tile(i, n, TileType.RAILROAD, "RAILROAD", 200, 0); }
    private static Tile util(int i, String n) { return new Tile(i, n, TileType.UTILITY, "UTILITY", 150, 0); }
    private static Tile prop(int i, String n, String group, int price) {
        return new Tile(i, n, TileType.PROPERTY, group, price, COLOR_BUILD_COST.get(group));
    }
}
