package org.dromara.web.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.dromara.common.mybatis.core.domain.BaseEntity;

import java.io.Serial;

/**
 * 桌游设计者审核日志 designer_audit。
 *
 * <p>biz_type：IDENTITY 身份申请 / WORK 作品投稿；action：APPROVE/REJECT。
 * 每次审核动作留痕，供管理后台「审核日志」追溯。
 *
 * @author dicego
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("designer_audit")
public class DesignerAuditEntity extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 业务类型：IDENTITY/WORK */
    private String bizType;

    /** 业务记录 id（apply.id 或 submission.id） */
    private Long bizId;

    /** 审核对象展示名（昵称或作品名） */
    private String targetName;

    /** 申请人/投稿人 user_id */
    private Long userId;

    /** 动作：APPROVE/REJECT */
    private String action;

    /** 审核意见 */
    private String note;

    /** 审核人 user_id */
    private Long reviewBy;

    /** 删除标志（0存在 1删除） */
    @TableLogic
    private String delFlag;
}
