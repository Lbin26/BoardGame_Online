package org.dromara.magicalathlete.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * 蛇形选序。规则：每名玩家<b>最多 4 名选手</b>，选序长度由玩家数推导，不再按人数写死特例。
 *
 * <ul>
 *   <li>两批，每批展示 {@code 2n} 张（n = 玩家数）；</li>
 *   <li>每批选序 {@code [1,2,…,n,n,…,2,1]}，每个座位每批恰好 2 手；</li>
 *   <li>两批合计 {@code 4n} 手，每人恰好 4 张；</li>
 *   <li>3 人双角色变体仍沿用同一选序，只是每场派出 2 名（总场次相应缩短）。</li>
 * </ul>
 *
 * <p>输入是座位序号 1..n，输出是每一次选牌由哪个座位执行。纯逻辑，无随机、无 IO。
 */
public final class DraftOrder {

    /** 每名玩家的选手上限；选序、牌池、批次全部由此推导 */
    public static final int MAX_RACERS_PER_PLAYER = 4;

    private static final int MIN_PLAYERS = 2;
    private static final int MAX_PLAYERS = 6;

    private DraftOrder() {
    }

    /**
     * 生成指定批次的选序（座位号列表，1-based）。两批选序相同，均为一个完整来回。
     *
     * @param playerCount 玩家数 2–6
     * @param batch       批次 0..{@link #batchCount()}-1
     */
    public static List<Integer> snake(int playerCount, int batch) {
        if (playerCount < MIN_PLAYERS || playerCount > MAX_PLAYERS) {
            throw new IllegalArgumentException("轮抽人数必须 2-6: " + playerCount);
        }
        if (batch < 0 || batch >= batchCount()) {
            throw new IllegalArgumentException("轮抽批次必须 0-" + (batchCount() - 1) + ": " + batch);
        }
        List<Integer> order = new ArrayList<>(poolSize(playerCount));
        for (int i = 1; i <= playerCount; i++) order.add(i);
        for (int i = playerCount; i >= 1; i--) order.add(i);
        return order;
    }

    /** 每批展示的牌数：玩家数 ×2 */
    public static int poolSize(int playerCount) {
        return 2 * playerCount;
    }

    /** 轮抽结束每人手牌数：恒为 4 */
    public static int racersPerPlayer(int playerCount) {
        return MAX_RACERS_PER_PLAYER;
    }

    /** 轮抽总批次：每人 4 张、每批每人 2 张 → 2 批 */
    public static int batchCount() {
        return MAX_RACERS_PER_PLAYER / 2;
    }

    /** 整局轮抽总手数：玩家数 × 4 */
    public static int totalPicks(int playerCount) {
        return playerCount * MAX_RACERS_PER_PLAYER;
    }
}
