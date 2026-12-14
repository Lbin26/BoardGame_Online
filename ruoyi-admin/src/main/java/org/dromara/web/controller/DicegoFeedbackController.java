package org.dromara.web.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.domain.R;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.system.api.model.LoginUser;
import org.dromara.web.domain.bo.FeedbackBo;
import org.dromara.web.domain.vo.FeedbackVo;
import org.dromara.web.service.IFeedbackService;
import org.springframework.validation.annotation.Validated;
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
 * 用户意见反馈：提交、我的意见、管理员查看与处理。
 *
 * <p>提交人与「我的意见」一律取登录态；管理员接口复用 designer 模块的超管口径。
 * 意见此前只存 localStorage，跨用户/跨设备隔离，管理员看不到——本控制器落库后解决。</p>
 *
 * @author dicego
 */
@Slf4j
@Validated
@RestController
@RequestMapping("/api/dicego/feedback")
@RequiredArgsConstructor
public class DicegoFeedbackController {

    private static final String SUPER_ADMIN_ROLE_KEY = "superadmin";

    private final IFeedbackService feedbackService;

    /* ============ 用户侧 ============ */

    /** 提交意见（提交人由登录态注入） */
    @PostMapping
    public R<Void> submit(@Valid @RequestBody FeedbackBo bo) {
        feedbackService.submit(bo);
        return R.ok();
    }

    /** 我提交过的意见（含处理状态） */
    @GetMapping("/mine")
    public R<List<FeedbackVo>> mine() {
        return R.ok(feedbackService.listMine());
    }

    /* ============ 管理员（仅超管） ============ */

    /** 全部用户意见，可按 status（0待查看 1已查看）过滤 */
    @GetMapping("/admin/list")
    public R<List<FeedbackVo>> adminList(@RequestParam(required = false) String status) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        return R.ok(feedbackService.listAll(status));
    }

    /** 标记单条意见为已查看 */
    @PutMapping("/admin/{id}/handle")
    public R<Void> handle(@PathVariable Long id) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        feedbackService.handle(id);
        return R.ok();
    }

    /** 一键处理全部待查看意见 */
    @PutMapping("/admin/handle-all")
    public R<Void> handleAll() {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        feedbackService.handleAll();
        return R.ok();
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
