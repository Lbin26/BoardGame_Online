package org.dromara.web.domain.bo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 意见反馈 入参（提交人由登录态注入，不接受前端传入）。
 *
 * @author dicego
 */
public record FeedbackBo(
    @NotBlank(message = "意见内容不能为空") @Size(max = 500, message = "意见不能超过 500 个字符") String content
) {
}
