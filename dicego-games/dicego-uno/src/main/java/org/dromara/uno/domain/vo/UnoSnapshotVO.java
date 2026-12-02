package org.dromara.uno.domain.vo;

import org.dromara.uno.domain.UnoCard.Color;

import java.util.List;

/**
 * 对局快照（按收件人个性化）：
 * <ul>
 *   <li>players[].hand 仅收件人自己的手牌非 null，其他人一律 null（只给 cardCount）；</li>
 *   <li>topCard 为弃牌堆顶，公开可见；</li>
 *   <li>rankings 仅在终局输出。</li>
 * </ul>
 * 服务端 broadcastPersonalized 按每个玩家独立调用 snapshot(name)，
 * 绝不把某个人的手牌广播给其他人。
 */
public record UnoSnapshotVO(
    String status,
    Integer currentSeatNo,
    Color currentColor,
    int direction,
    CardVO topCard,
    int drawPileSize,
    int discardPileSize,
    List<PlayerVO> players,
    List<RankVO> rankings,
    Integer winnerSeatNo,
    int winnerScore,
    UnoWindowVO pendingUno
) {
    /** 抓喊窗口：seatNo 为剩 1 张的玩家，deadlineMs 为服务端截止时间戳。 */
    public record UnoWindowVO(int seatNo, long deadlineMs) {
    }
    public record CardVO(String cardId, String color, String type, int number, int points) {
    }

    /**
     * hand 为 null 表示「他人手牌不可见」；仅本人视角输出完整手牌。
     */
    public record PlayerVO(int seatNo, String name, boolean online, boolean afk,
                           int cardCount, List<CardVO> hand) {
    }

    public record RankVO(int seatNo, String name, int handScore, int score, int rank) {
    }
}
