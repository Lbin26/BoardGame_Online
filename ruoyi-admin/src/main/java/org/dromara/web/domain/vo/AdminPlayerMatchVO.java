package org.dromara.web.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员后台：指定玩家的一条对局明细。
 */
@Data
public class AdminPlayerMatchVO {

    private String matchNo;

    private String gameCode;

    private Integer playerCount;

    private Integer seatNo;

    private Integer rankNo;

    private Integer score;

    private Boolean win;

    /** 1 进行中 2 已结束 3 异常中止 */
    private String status;

    private LocalDateTime startTime;

    private LocalDateTime endTime;
}
