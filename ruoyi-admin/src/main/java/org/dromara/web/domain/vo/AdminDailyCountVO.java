package org.dromara.web.domain.vo;

import lombok.Data;

/**
 * 管理员后台：按天聚合的对局数，用于近 7 日趋势图。
 */
@Data
public class AdminDailyCountVO {

    /** 日期，格式 MM-dd */
    private String day;

    /** 当日对局数 */
    private Long count;
}
