package org.dromara.web.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员后台：指定玩家在某款游戏上的统计。
 */
@Data
public class AdminPlayerGameStatVO {

    private String gameCode;

    private String gameName;

    /** 参与场次 */
    private Long matches;

    /** 获胜场次 */
    private Long wins;

    /** 胜率百分比 0-100 */
    private Double winRate;

    /** 平均名次 */
    private Double avgRank;

    /** 最近参与时间 */
    private LocalDateTime lastPlayAt;
}
