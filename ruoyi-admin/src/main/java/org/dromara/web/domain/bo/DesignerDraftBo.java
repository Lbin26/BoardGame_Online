package org.dromara.web.domain.bo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 草稿新建/更新 入参（user_id 由登录态注入，不接受前端传入）。
 *
 * @author dicego
 */
public record DesignerDraftBo(
    Long id,
    @NotBlank(message = "草稿名称不能为空") @Size(max = 100, message = "草稿名称不能超过 100 个字符") String name,
    String gameText,
    String configText
) {
}
