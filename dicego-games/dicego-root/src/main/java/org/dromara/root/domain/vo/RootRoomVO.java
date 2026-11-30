package org.dromara.root.domain.vo;

import org.dromara.game.common.enums.RoomStatus;

import java.util.List;
import java.util.Set;

/**
 * 房间座位视图：4 个派系座位固定输出（空座也输出），前端按派系卡渲染。
 */
public record RootRoomVO(
    String roomId,
    String hostName,
    int maxPlayers,
    RoomStatus status,
    List<SeatVO> seats,
    Integer mySeatNo,
    Set<String> afkPlayers
) {
    public record SeatVO(int seatNo, String factionCode, String factionName, String color,
                         String name, boolean online, boolean afk) {
    }
}
