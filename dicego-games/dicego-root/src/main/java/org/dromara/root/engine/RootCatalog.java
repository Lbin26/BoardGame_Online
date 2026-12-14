package org.dromara.root.engine;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 茂林源记开局配置表：猫建筑、鹰领袖/法令大臣、游侠身份/道具。
 *
 * <p>本表只承载 SETUP 阶段的静态配置。领袖大臣数与游侠道具沿用常见简化口径，
 * 精确官方配置待用户提供规则书后替换常量即可，不需要改引擎分支。
 */
public final class RootCatalog {

    private RootCatalog() {
    }

    /** 猫的三类起手建筑，按玩家选择顺序依次放置 */
    public static final List<String> BUILDING_TYPES = List.of("RECRUITER", "WORKSHOP", "SAWMILL");

    public static final Map<String, String> BUILDING_LABELS = Map.of(
        "KEEP", "城堡",
        "RECRUITER", "征兵处",
        "WORKSHOP", "工坊",
        "SAWMILL", "锯木厂",
        "NEST", "鸟巢",
        "BASE", "基地"
    );

    /** 鹰法令轨 */
    public static final List<String> DECREE_TRACKS = List.of("RECRUIT", "MOVE", "BUILD", "DISCORD");

    public record LeaderDef(String key, String label, Map<String, Integer> ministers, String detail) {
    }

    public record VagabondDef(String key, String label, List<String> items, int questCount, String detail) {
    }

    public static final List<LeaderDef> LEADERS = List.of(
        new LeaderDef("DESPOT", "专制者", ministers(2, 1, 1, 0), "偏爱征兵与行军"),
        new LeaderDef("GRAND_DUKE", "大公", ministers(1, 2, 1, 0), "偏爱行军与建造"),
        new LeaderDef("CHIEF", "首领", ministers(1, 1, 2, 0), "偏爱建造与扩张"),
        new LeaderDef("CAVEMAN", "穴居人", ministers(1, 1, 1, 1), "兼顾四条法令轨")
    );

    public static final List<VagabondDef> VAGABONDS = List.of(
        new VagabondDef("THIEF", "盗贼", List.of("TORCH", "KITE", "SWORD", "COIN"), 2, "灯具 + 风筝 + 剑 + 钱币"),
        new VagabondDef("RANGER", "游侠", List.of("BOW", "TORCH", "KITE", "COIN"), 2, "弓 + 灯具 + 风筝 + 钱币"),
        new VagabondDef("WARRIOR", "战士", List.of("SWORD", "SHIELD", "TORCH", "COIN"), 2, "剑 + 盾 + 灯具 + 钱币"),
        new VagabondDef("RONIN", "浪人", List.of("SWORD", "KITE", "COIN"), 2, "剑 + 风筝 + 钱币")
    );

    private static Map<String, Integer> ministers(int recruit, int move, int build, int discord) {
        Map<String, Integer> map = new LinkedHashMap<>();
        map.put("RECRUIT", recruit);
        map.put("MOVE", move);
        map.put("BUILD", build);
        map.put("DISCORD", discord);
        return map;
    }

    public static LeaderDef leader(String key) {
        for (LeaderDef def : LEADERS) {
            if (def.key().equals(key)) return def;
        }
        return null;
    }

    public static VagabondDef vagabond(String key) {
        for (VagabondDef def : VAGABONDS) {
            if (def.key().equals(key)) return def;
        }
        return null;
    }
}
