package org.dromara.web.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理员后台：指定玩家的游戏数据总览。
 */
@Data
public class AdminPlayerStatsVO {

    private Long userId;

    private String userName;

    private String nickName;

    private LocalDateTime registerTime;

    /** 累计参与场次 */
    private Long totalMatches;

    /** 获胜场次 */
    private Long wins;

    /** 胜率百分比 0-100 */
    private Double winRate;

    /** 平均名次 */
    private Double avgRank;

    /** 累计得分（各游戏口径不同，仅作参考） */
    private Long totalScore;

    /** 最近参与时间 */
    private LocalDateTime lastPlayAt;

    private List<AdminPlayerGameStatVO> games;

    private List<AdminPlayerMatchVO> matches;
}
