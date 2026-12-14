package org.dromara.web.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 作品投稿列表项（设计者本人查看 + 管理后台审核共用）。
 *
 * <p>列表接口不返回 game_text 全文，避免大文本拖慢列表；详情按需单独取。
 *
 * @author dicego
 */
@Data
public class DesignerSubmissionVo {

    private Long id;

    private Long userId;

    private String workName;

    private String description;

    /** 作品附件 sys_oss.id */
    private Long fileOssId;

    /** 作品附件原始文件名 */
    private String fileName;

    /** 作品附件下载地址（由 fileOssId 生成，前端直接打开） */
    private String fileUrl;

    /** 作品海报 sys_oss.id */
    private Long posterOssId;

    /** 作品海报原始文件名 */
    private String posterName;

    /** 作品海报直显地址（无需 token，供 img 标签加载） */
    private String posterUrl;

    /** PENDING/APPROVED/REJECTED */
    private String status;

    private String reviewNote;

    private LocalDateTime createTime;

    private LocalDateTime reviewTime;
}
