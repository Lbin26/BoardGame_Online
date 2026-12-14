package org.dromara.web.domain.bo;

import jakarta.validation.constraints.NotNull;

/**
 * 审核设计者申请 / 作品投稿 入参。
 *
 * @param approve true 通过，false 拒绝
 * @param note    审核意见（拒绝时必填，前端保证；后端仅做长度兜底）
 *
 * @author dicego
 */
public record DesignerReviewBo(
    @NotNull(message = "审核结论不能为空") Boolean approve,
    String note
) {
}
