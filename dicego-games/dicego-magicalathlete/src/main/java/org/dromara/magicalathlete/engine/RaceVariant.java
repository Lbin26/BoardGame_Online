package org.dromara.magicalathlete.engine;

import java.util.List;

/**
 * 人数变体（D9 / game.yaml.variants）。
 *
 * <p>规则里 3 人局同时存在「普通局」与「3 人双角色局」两种口径，双角色必须显式开关，
 * 默认 {@link #NORMAL}。所有变体统一遵守“每人最多 4 名选手”：轮抽参数一律走
 * {@link DraftOrder}，变体只影响每场派出人数与总场次。
 *
 * <p>双角色局把每个真实座位展开为 {@code racersPerSeat()} 个「参赛号 lane」：
 * seat1→lane1,2；seat2→lane3,4；seat3→lane5,6。{@link RaceSession} 只认 seatNo，
 * 这里把 lane 当作它的 seatNo 传入，引擎与全部能力 handler 无需改动。
 * 因为每人最多 4 名、每场派 2 名，双角色局总场次为 2（普通局仍为 4）。
 */
public enum RaceVariant {
    /** 2–6 人普通局：每人 4 名、每场 1 名、两批蛇形、四场比赛 */
    NORMAL,
    /** 2 人局：按普通口径每人 4 名（旧版 8 名特例已移除） */
    TWO_PLAYER,
    /** 3 人双角色局：每人 4 名、每场 2 名、两批蛇形、两场比赛 */
    THREE_DOUBLE;

    /** 每座位每场派出的选手数 */
    public int racersPerSeat() {
        return this == THREE_DOUBLE ? 2 : 1;
    }

    /** 轮抽批次：所有变体统一 2 批 */
    public int batchCount() {
        return DraftOrder.batchCount();
    }

    /** 每批展示的牌数：玩家数 ×2 */
    public int poolSize(int playerCount) {
        return DraftOrder.poolSize(playerCount);
    }

    /** 轮抽结束每人手牌数：恒为 4 */
    public int racersPerPlayer(int playerCount) {
        return DraftOrder.racersPerPlayer(playerCount);
    }

    /** 总场次：双角色每场派 2 名，4 名只够 2 场 */
    public int totalRaces() {
        return this == THREE_DOUBLE ? 2 : 4;
    }

    /** 本批选序（座位号列表） */
    public List<Integer> pickOrder(int playerCount, int batch) {
        return DraftOrder.snake(playerCount, batch);
    }

    /** 参赛者总数（= 真实座位数 × 每座位选手数） */
    public int laneCount(int playerCount) {
        return playerCount * racersPerSeat();
    }

    /** 真实座位 + 该座位的第 slot 名选手（slot 从 0 起）→ 参赛号 lane */
    public int laneOf(int seatNo, int slot) {
        if (this != THREE_DOUBLE) return seatNo;
        return (seatNo - 1) * 2 + slot + 1;
    }

    /** 参赛号 lane → 归属的真实座位 */
    public int seatOfLane(int lane) {
        if (this != THREE_DOUBLE) return lane;
        return (lane - 1) / 2 + 1;
    }

    /** 参赛号 lane → 该座位的第几名选手（0 起） */
    public int slotOfLane(int lane) {
        if (this != THREE_DOUBLE) return 0;
        return (lane - 1) % 2;
    }

    /** 按人数推断默认变体 */
    public static RaceVariant defaultOf(int playerCount) {
        return playerCount == 2 ? TWO_PLAYER : NORMAL;
    }

    /** 解析 START_GAME 的 variant 参数；非法值按默认处理，仅 3 人局允许双角色 */
    public static RaceVariant of(int playerCount, String raw) {
        if (raw != null && "THREE_DOUBLE".equalsIgnoreCase(raw.trim()) && playerCount == 3) {
            return THREE_DOUBLE;
        }
        return defaultOf(playerCount);
    }
}
