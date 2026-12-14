package org.dromara.web.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.dromara.common.mybatis.core.domain.BaseEntity;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 桌游设计者作品投稿 designer_submission。
 *
 * <p>status：PENDING 待审核 / APPROVED 已上架 / REJECTED 已拒绝。
 *
 * @author dicego
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("designer_submission")
public class DesignerSubmissionEntity extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 投稿设计者 user_id */
    private Long userId;

    /** 作品名称 */
    private String workName;

    /** 游戏文档文本（YAML） */
    private String gameText;

    /** 作品简介 */
    private String description;

    /** 作品附件 sys_oss.id（pdf/md/doc/docx/txt） */
    private Long fileOssId;

    /** 作品附件原始文件名 */
    private String fileName;

    /** 作品海报 sys_oss.id（jpg/png/gif/webp） */
    private Long posterOssId;

    /** 作品海报原始文件名 */
    private String posterName;

    /** 状态：PENDING/APPROVED/REJECTED */
    private String status;

    /** 审核意见 */
    private String reviewNote;

    /** 审核人 user_id */
    private Long reviewBy;

    /** 审核时间 */
    private LocalDateTime reviewTime;

    /** 删除标志（0存在 1删除） */
    @TableLogic
    private String delFlag;
}
