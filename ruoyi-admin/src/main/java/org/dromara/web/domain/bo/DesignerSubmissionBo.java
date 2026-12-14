package org.dromara.web.domain.bo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 作品投稿 入参（user_id 由登录态注入，不接受前端传入）。
 *
 * @author dicego
 */
public record DesignerSubmissionBo(
    @NotBlank(message = "作品名称不能为空") @Size(max = 100, message = "作品名称不能超过 100 个字符") String workName,
    @Size(max = 1000, message = "作品简介不能超过 1000 个字符") String description,
    String gameText,
    /** 作品附件 sys_oss.id（先调 /api/designer-file/upload 上传得到） */
    Long fileOssId,
    @Size(max = 255, message = "附件文件名过长") String fileName,
    /** 作品海报 sys_oss.id（先调 /api/designer-file/poster/upload 上传得到） */
    Long posterOssId,
    @Size(max = 255, message = "海报文件名过长") String posterName
) {
}
