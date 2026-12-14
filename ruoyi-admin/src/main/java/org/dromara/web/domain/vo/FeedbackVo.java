package org.dromara.web.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 意见反馈列表项（用户看自己的、管理员看全部，共用同一结构）。
 *
 * @author dicego
 */
@Data
public class FeedbackVo {

    private Long id;

    private Long userId;

    private String userName;

    private String nickName;

    private String content;

    /** 0 待查看 1 已查看 */
    private Integer status;

    private LocalDateTime createTime;

    /** 管理员查看时间（未查看为 null） */
    private LocalDateTime updateTime;
}
