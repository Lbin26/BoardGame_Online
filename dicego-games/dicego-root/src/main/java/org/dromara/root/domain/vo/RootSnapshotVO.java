package org.dromara.root.domain.vo;

import java.util.List;
import java.util.Map;

/**
 * 茂林源记全量快照。地图棋子、花色统治、计分轨为公开信息；
 * 手牌按收件人裁剪——仅自己的手牌展开，他人只给数量。
 *
 * <p>仍走 STATE_SYNC 统一推送，由 {@code RootRoom.snapshot(viewerName)} 定制。
 */
public record RootSnapshotVO(
    String phase,
    String step,
    int round,
    int currentSeatNo,
    int victoryTarget,
    int actionsLeft,
    /** 黎明/夜晚已确认的座位号；白天为空 */
    List<Integer> stepConfirms,
    List<PlayerVO> players,
    List<ClearingVO> clearings,
    List<CardVO> myHand,
    int deckCount,
    DominanceVO dominance,
    List<EventVO> events,
    List<RankingVO> rankings
) {
    public record PlayerVO(
        int seatNo,
        String factionCode,
        String factionName,
        String color,
        String name,
        boolean online,
        boolean afk,
        int vp,
        int cards,
        int warriors,
        int buildings,
        int tokens,
        String scoreDetail
    ) {
    }

    /** 一处清空地及其上的棋子（count 为该玩家在该地的同类棋子数） */
    public record ClearingVO(
        String id,
        String name,
        String suit,
        int slots,
        int rulerSeatNo,
        List<PieceVO> pieces
    ) {
    }

    /** kind: WARRIOR / BUILDING / TOKEN / RUIN */
    public record PieceVO(int seatNo, String kind, int count) {
    }

    /** 手牌；craftable 表示当前是否具备制作条件（供前端置灰） */
    public record CardVO(
        String key,
        String suit,
        String name,
        String kind,
        int vp,
        boolean craftable,
        String imageKey
    ) {
    }

    /** 已激活的支配卡：激活后改用支配胜利条件；suit 决定控制判定 */
    public record DominanceVO(int seatNo, String suit, String key, boolean active) {
    }

    public record EventVO(long seq, String code, String message, Map<String, Object> data) {
    }

    public record RankingVO(int seatNo, String name, String factionName, int vp, int rankNo) {
    }

    /** 等待中快照（引擎尚未创建时由房间给出） */
    public static RootSnapshotVO waiting() {
        return new RootSnapshotVO("WAITING", "", 0, 0, 30, 0, List.of(),
            List.of(), List.of(), List.of(), 0, null, List.of(), List.of());
    }
}
