package org.dromara.ek.domain.vo;

import java.util.List;

/**
 * 对局快照（按收件人个性化）：
 * <ul>
 *   <li>players[].hand 仅收件人自己的手牌非 null，其他人一律 null（只给 cardCount）；</li>
 *   <li>drawPileSize 公开，但牌堆顺序绝不进快照；预见/偷牌等私有信息走 PRIVATE_INFO；</li>
 *   <li>pendingExplodeSeat 表示有人摸到爆炸猫等待拆弹；rankings 仅在终局输出。</li>
 * </ul>
 */
public record EKSnapshotVO(
    String status,
    String phase,
    Integer currentSeatNo,
    int pendingDrawCount,
    Integer pendingExplodeSeat,
    boolean myPendingExplode,
    int drawPileSize,
    List<PlayerVO> players,
    List<RankVO> rankings,
    Integer winnerSeatNo
) {
    public record CardVO(String cardId, String type, String catKind) {
    }

    /** hand 为 null 表示他人手牌不可见；仅本人视角输出完整手牌。 */
    public record PlayerVO(int seatNo, String name, boolean online, boolean afk,
                           boolean alive, int cardCount, List<CardVO> hand) {
    }

    public record RankVO(int seatNo, String name, int score, int rank) {
    }
}
