package org.dromara.mp.domain.vo;

import java.util.List;
import java.util.Map;

/**
 * 对局快照。大富翁无隐藏信息——现金、地产、建筑、卡堆余量全部公开，
 * 故快照中立群发即可，无需像爆炸猫按 viewer 个性化。
 *
 * <ul>
 *   <li>tiles 为固定 40 格静态数据，前端首次加载可缓存，此处仍下发便于自包含；</li>
 *   <li>ownership: tileIndex -> seatNo；houses: tileIndex -> 房屋数(5=酒店)；</li>
 *   <li>rankings 仅在终局输出。</li>
 * </ul>
 */
public record MPSnapshotVO(
    String status,
    String phase,
    int currentSeatNo,
    int round,
    Integer pendingBuyIndex,
    Integer lastD1,
    Integer lastD2,
    String lastMessage,
    Map<Integer, Integer> ownership,
    List<PlayerVO> players,
    Map<String, Integer> chanceAndCommunitySize,
    List<RankVO> rankings,
    Integer winnerSeatNo
) {
    /** 单个玩家公开状态。 */
    public record PlayerVO(int seatNo, String name, boolean online, boolean afk, boolean alive,
                           boolean inJail, int jailTurns, int getOutCards, int cash, int position,
                           int netWorth, Map<Integer, Integer> houses) {
    }

    public record RankVO(int seatNo, String name, int score, int rank) {
    }
}
