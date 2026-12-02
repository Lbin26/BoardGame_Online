package org.dromara.web.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员后台：实时房间摘要（内存房间，非数据库表）。
 */
@Data
public class AdminRoomVO {

    private String roomId;

    /** 数据库口径的 game_code，如 halli_galli */
    private String gameCode;

    private String hostName;

    /** WAITING / PLAYING / FINISHED / CLOSED */
    private String status;

    /** 当前是否有玩家连接 */
    private Boolean online;

    private LocalDateTime createdAt;

    private LocalDateTime lastActivityAt;
}
