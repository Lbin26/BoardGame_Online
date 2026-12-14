package org.dromara.root.engine;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 茂林源记地图棋盘：1:1 复刻用户线稿，13 处清空地、22 条道路。
 *
 * <p>坐标采用 0-100 百分比，与前端 rootBoard.ts 完全一致；圆内方块为建筑槽，
 * 菱形为遗迹。本类为纯数据，便于 JDK17 独立编译验证。
 */
public final class RootBoard {

    private RootBoard() {
    }

    /** 卡牌 / 清空地花色；鸟为万能花色，只用于卡牌 */
    public enum Suit {
        MOUSE("鼠", "🐭"), RABBIT("兔", "🐰"), FOX("狐", "🦊"), BIRD("鸟", "🐦");

        public final String zh;
        public final String emoji;

        Suit(String zh, String emoji) {
            this.zh = zh;
            this.emoji = emoji;
        }

        public static Suit of(String code) {
            if (code == null) return null;
            for (Suit s : values()) if (s.name().equalsIgnoreCase(code)) return s;
            return null;
        }
    }

    /** ruin=true 表示该清空地有遗迹（线稿中的菱形） */
    public record Clearing(String id, String name, Suit suit, int slots, double x, double y, boolean ruin) {
    }

    /** 13 处清空地；坐标、槽位、遗迹标记与前端逐项一致 */
    public static final List<Clearing> CLEARINGS = List.of(
        new Clearing("c1", "白鼠原", Suit.MOUSE, 1, 16, 13, false),
        new Clearing("c2", "狐径", Suit.FOX, 2, 50, 12, false),
        new Clearing("c3", "兔丘", Suit.RABBIT, 2, 84, 16, false),
        new Clearing("c4", "鼠巢", Suit.MOUSE, 1, 30, 30, false),
        new Clearing("c6", "小鼠林", Suit.MOUSE, 1, 58, 30, true),
        new Clearing("c9", "狐溪", Suit.FOX, 2, 13, 51, false),
        new Clearing("c5", "长兔谷", Suit.RABBIT, 3, 38, 51, false),
        new Clearing("c7", "赤狐岭", Suit.FOX, 1, 64, 54, true),
        new Clearing("c8", "兔穴", Suit.RABBIT, 1, 88, 50, true),
        new Clearing("c10", "月兔坪", Suit.RABBIT, 1, 15, 82, false),
        new Clearing("c11", "鼠王庭", Suit.MOUSE, 2, 40, 84, true),
        new Clearing("c13", "灰松鼠岗", Suit.MOUSE, 1, 66, 85, false),
        new Clearing("c12", "火狐坡", Suit.FOX, 1, 89, 85, false)
    );

    /**
     * 地图四角。当前拓扑没有度数 1 的节点，角落只能按坐标显式声明。
     * 四角各恰好 3 个邻居，对应猫开局 3 座建筑与 3 个相邻布置位。
     */
    public static final List<String> CORNER_IDS = List.of("c1", "c3", "c10", "c12");

    /** 角落对角映射：猫选城堡后，鹰巢放在对角角落 */
    private static final Map<String, String> OPPOSITE_CORNER = Map.of(
        "c1", "c12", "c12", "c1",
        "c3", "c10", "c10", "c3"
    );

    public static boolean isCorner(String id) {
        return id != null && CORNER_IDS.contains(id);
    }

    public static String oppositeCorner(String id) {
        return id == null ? null : OPPOSITE_CORNER.get(id);
    }

    /** 道路 22 条，与前端 RootBoard.PATH_LINKS 一致 */
    public static final List<String[]> PATHS = List.of(
        new String[]{"c1", "c2"}, new String[]{"c2", "c3"},
        new String[]{"c1", "c4"}, new String[]{"c4", "c2"},
        new String[]{"c1", "c9"}, new String[]{"c4", "c9"},
        new String[]{"c4", "c6"}, new String[]{"c6", "c3"},
        new String[]{"c6", "c5"}, new String[]{"c6", "c7"},
        new String[]{"c9", "c5"}, new String[]{"c9", "c10"},
        new String[]{"c5", "c10"}, new String[]{"c5", "c7"},
        new String[]{"c7", "c8"}, new String[]{"c7", "c11"},
        new String[]{"c7", "c12"}, new String[]{"c3", "c8"},
        new String[]{"c8", "c12"}, new String[]{"c10", "c11"},
        new String[]{"c11", "c13"}, new String[]{"c13", "c12"}
    );

    private static final Map<String, Clearing> BY_ID = new LinkedHashMap<>();
    private static final Map<String, Set<String>> ADJ = new HashMap<>();

    static {
        for (Clearing c : CLEARINGS) {
            BY_ID.put(c.id(), c);
            ADJ.put(c.id(), new LinkedHashSet<>());
        }
        for (String[] p : PATHS) {
            ADJ.get(p[0]).add(p[1]);
            ADJ.get(p[1]).add(p[0]);
        }
    }

    public static Clearing clearing(String id) {
        return BY_ID.get(id);
    }

    /** 有遗迹的清空地 id 集合 */
    public static Set<String> ruins() {
        Set<String> ids = new LinkedHashSet<>();
        for (Clearing c : CLEARINGS) if (c.ruin()) ids.add(c.id());
        return ids;
    }

    public static Set<String> neighbors(String id) {
        Set<String> n = ADJ.get(id);
        return n == null ? Set.of() : n;
    }

    public static boolean adjacent(String a, String b) {
        Set<String> n = ADJ.get(a);
        return n != null && n.contains(b);
    }
}
