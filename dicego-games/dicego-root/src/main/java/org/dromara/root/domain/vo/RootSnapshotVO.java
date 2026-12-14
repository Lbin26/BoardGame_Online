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
    /** 仅联盟本人可见的民意牌堆；他人为空 */
    List<CardVO> mySupporters,
    int deckCount,
    DominanceVO dominance,
    /** SETUP 阶段的配置；非 SETUP 为 null */
    SetupVO setup,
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
        String scoreDetail,
        String leaderKey,
        String vagabondKey,
        int supporterCount,
        /** 按花色统计的可用制作件；BIRD 为万能件总数 */
        Map<String, Integer> craftPieces
    ) {
    }

    /** SETUP 当前步骤与合法选项；clearings 为当前可点选的清空地 */
    public record SetupVO(
        String stage,
        int actorSeatNo,
        String hint,
        List<String> clearings,
        List<String> buildings,
        List<OptionVO> leaders,
        List<OptionVO> vagabonds
    ) {
    }

    public record OptionVO(String key, String label, String detail) {
    }

    /** 一处清空地的统治分：只有士兵+建筑计入，标记与游侠棋子为 0 */
    public record RuleScoreVO(int seatNo, int score) {
    }

    /** 一处清空地及其上的棋子（count 为该玩家在该地的同类棋子数） */
    public record ClearingVO(
        String id,
        String name,
        String suit,
        int slots,
        int rulerSeatNo,
        List<PieceVO> pieces,
        /** 各派系在该地的统治分，用于前端说明为何无人统治 */
        List<RuleScoreVO> ruleScores,
        /** 建筑子类型 → 数量（KEEP 是标记，不计入） */
        Map<String, Integer> buildingCounts
    ) {
        public ClearingVO(String id, String name, String suit, int slots, int rulerSeatNo, List<PieceVO> pieces) {
            this(id, name, suit, slots, rulerSeatNo, pieces, List.of(), Map.of());
        }
    }

    /** kind: WARRIOR / BUILDING / TOKEN / RUIN；subtype 仅 BUILDING 有意义 */
    public record PieceVO(int seatNo, String kind, int count, String subtype) {
        public PieceVO(int seatNo, String kind, int count) {
            this(seatNo, kind, count, null);
        }
    }

    /** 手牌；craftable 表示当前是否具备制作条件（供前端置灰） */
    public record CardVO(
        String key,
        String suit,
        String name,
        String kind,
        int vp,
        boolean craftable,
        String imageKey,
        int craftCost,
        String effect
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
            List.of(), List.of(), List.of(), List.of(), 0, null, null, List.of(), List.of());
    }
}
