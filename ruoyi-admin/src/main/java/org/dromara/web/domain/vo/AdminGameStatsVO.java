package org.dromara.web.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员后台：单款游戏的游玩数据与热度。
 *
 * <p>基础字段来自 game_definition，聚合字段来自 game_match / game_match_player，
 * 实时房间数来自各游戏的 GameRoomManager（房间是内存对象，不落 game_room 表）。
 */
@Data
public class AdminGameStatsVO {

    private String gameCode;

    private String gameName;

    private String zoneCode;

    /** 1 已上线，0 未上线 */
    private Integer playable;

    private Integer sortNo;

    /** 视为上线时间 */
    private LocalDateTime createTime;

    /** 累计对局数（已排除逻辑删除） */
    private Long totalMatches;

    /** 近 7 日对局数 */
    private Long recentMatches;

    /** 已结束对局的平均时长（分钟） */
    private Double avgMinutes;

    /** 参与过的登录用户数（排除游客哨兵） */
    private Long players;

    /** 胜率百分比 0-100 */
    private Double winRate;

    /** 当前内存中的房间数 */
    private Integer activeRooms;

    /** 当前有玩家连接的房间数 */
    private Integer connectedRooms;

    /** 热度 0-100，后端按统一公式计算后下发 */
    private Integer heat;
}
