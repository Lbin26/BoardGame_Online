package org.dromara.web.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审核日志项。
 *
 * @author dicego
 */
@Data
public class DesignerAuditVo {

    private Long id;

    /** IDENTITY 身份申请 / WORK 作品投稿 */
    private String bizType;

    private Long bizId;

    private String targetName;

    private Long userId;

    /** APPROVE/REJECT */
    private String action;

    private String note;

    private LocalDateTime createTime;
}
