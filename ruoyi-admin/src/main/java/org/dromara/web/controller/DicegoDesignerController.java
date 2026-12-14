package org.dromara.web.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.domain.R;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.system.api.model.LoginUser;
import org.dromara.web.domain.bo.DesignerDraftBo;
import org.dromara.web.domain.bo.DesignerReviewBo;
import org.dromara.web.domain.bo.DesignerSubmissionBo;
import org.dromara.web.domain.entity.DesignerDraftEntity;
import org.dromara.web.domain.vo.DesignerAuditVo;
import org.dromara.web.domain.vo.DesignerDraftVo;
import org.dromara.web.domain.vo.DesignerSubmissionVo;
import org.dromara.web.service.IDesignerService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 桌游设计工作台：草稿、作品投稿（所有登录用户可用）+ 管理后台作品审核。
 *
 * <p>身份口径：已取消「桌游设计者」专属身份，任何登录用户都能设计。
 * 所有涉及当前用户的数据读写一律取 LoginHelper 登录态，不接受前端传 user_id。
 * 仅「作品审核」接口限定超管。</p>
 *
 * @author dicego
 */
@Slf4j
@Validated
@RestController
@RequestMapping("/api/dicego/designer")
@RequiredArgsConstructor
public class DicegoDesignerController {

    private static final String SUPER_ADMIN_ROLE_KEY = "superadmin";

    private final IDesignerService designerService;

    /* ============ 作品投稿（所有登录用户） ============ */

    /** 投稿作品 */
    @PostMapping("/work")
    public R<Void> submitWork(@Valid @RequestBody DesignerSubmissionBo bo) {
        designerService.submitWork(bo);
        return R.ok();
    }

    /** 我的投稿列表 */
    @GetMapping("/works")
    public R<List<DesignerSubmissionVo>> myWorks() {
        return R.ok(designerService.listMyWorks());
    }

    /* ============ 草稿（所有登录用户） ============ */

    /** 我的草稿列表 */
    @GetMapping("/drafts")
    public R<List<DesignerDraftVo>> drafts() {
        return R.ok(designerService.listDrafts());
    }

    /** 草稿详情（含全文） */
    @GetMapping("/draft/{id}")
    public R<DesignerDraftEntity> draft(@PathVariable Long id) {
        return R.ok(designerService.getDraft(id));
    }

    /** 新建 / 更新草稿 */
    @PostMapping("/draft")
    public R<Long> saveDraft(@Valid @RequestBody DesignerDraftBo bo) {
        return R.ok(designerService.saveDraft(bo));
    }

    /** 删除草稿 */
    @DeleteMapping("/draft/{id}")
    public R<Void> deleteDraft(@PathVariable Long id) {
        designerService.deleteDraft(id);
        return R.ok();
    }

    /* ============ 管理后台：作品审核（仅超管） ============ */

    /** 全部作品投稿，可按 status 过滤 */
    @GetMapping("/admin/works")
    public R<List<DesignerSubmissionVo>> adminWorks(@RequestParam(required = false) String status) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        return R.ok(designerService.listAllWorks(status));
    }

    /** 审核作品投稿 */
    @PutMapping("/admin/work/{id}/review")
    public R<Void> reviewWork(@PathVariable Long id, @Valid @RequestBody DesignerReviewBo bo) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        designerService.reviewWork(id, bo);
        return R.ok();
    }

    /** 审核日志，可按 bizType 过滤 */
    @GetMapping("/admin/audits")
    public R<List<DesignerAuditVo>> audits(@RequestParam(required = false) String bizType) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        return R.ok(designerService.listAudits(bizType));
    }

    /* ============ 鉴权 helper ============ */

    /** 超管判定：框架内置 admin 或 role_key=superadmin，与现有后台一致 */
    private boolean isSuperAdmin() {
        try {
            if (LoginHelper.isSuperAdmin()) {
                return true;
            }
            LoginUser user = LoginHelper.getLoginUser();
            return user != null && user.getRoles() != null
                && user.getRoles().stream()
                    .anyMatch(r -> SUPER_ADMIN_ROLE_KEY.equals(r.getRoleKey()));
        } catch (Exception e) {
            log.debug("管理员权限校验失败: {}", e.getMessage());
            return false;
        }
    }
}
