package org.dromara.ludo.domain.vo;

import java.util.List;

/**
 * 飞行棋全量快照。飞行棋没有隐藏信息，所有收件人共用同一份快照（可全量广播）。
 *
 * <p>phase 为引擎阶段（AWAIT_ROLL / AWAIT_MOVE / FINISHED），status 为房间状态；
 * trackPos 为跑道绝对格 0-51，homePos 为终点航道 0-5，均用 null 表示不适用。
 */
public record LudoSnapshotVO(
    String phase,
    String status,
    Integer currentSeatNo,
    Integer dice,
    List<PieceVO> pieces,
    String lastEvent,
    List<RankVO> rankings
) {

    public record PieceVO(
        int seatNo,
        String playerName,
        String color,
        int pieceId,
        String state,
        Integer trackPos,
        Integer homePos,
        int progress
    ) {
    }

    public record RankVO(int seatNo, String playerName, int rank, int finishedCount) {
    }
}
