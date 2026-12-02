package org.dromara.web.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * 管理员后台总览：四个平台级指标 + 近 7 日对局趋势。
 */
@Data
public class AdminOverviewVO {

    private Long totalUsers;

    private Long totalMatches;

    private Long onlineCount;

    private Long playingRooms;

    private List<AdminDailyCountVO> trend;
}
