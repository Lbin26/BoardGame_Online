package org.dromara.web.service;

import org.dromara.web.domain.bo.DesignerDraftBo;
import org.dromara.web.domain.bo.DesignerReviewBo;
import org.dromara.web.domain.bo.DesignerSubmissionBo;
import org.dromara.web.domain.entity.DesignerDraftEntity;
import org.dromara.web.domain.entity.DesignerSubmissionEntity;
import org.dromara.web.domain.vo.DesignerAuditVo;
import org.dromara.web.domain.vo.DesignerDraftVo;
import org.dromara.web.domain.vo.DesignerSubmissionVo;

import java.util.List;

/**
 * 桌游设计工作台业务：草稿 / 作品投稿 / 作品审核（所有登录用户可用，无身份门槛）。
 *
 * @author dicego
 */
public interface IDesignerService {

    /** 提交作品投稿 */
    void submitWork(DesignerSubmissionBo bo);

    /** 我的投稿列表 */
    List<DesignerSubmissionVo> listMyWorks();

    /** 全部投稿（管理后台） */
    List<DesignerSubmissionVo> listAllWorks(String status);

    /** 审核作品投稿 */
    void reviewWork(Long submissionId, DesignerReviewBo bo);

    /** 审核日志（管理后台，倒序） */
    List<DesignerAuditVo> listAudits(String bizType);

    /* ---------- 草稿 ---------- */

    /** 新建/更新草稿，返回草稿 id */
    Long saveDraft(DesignerDraftBo bo);

    /** 我的草稿列表 */
    List<DesignerDraftVo> listDrafts();

    /** 草稿详情（含全文，仅本人） */
    DesignerDraftEntity getDraft(Long draftId);

    /** 删除草稿（仅本人） */
    void deleteDraft(Long draftId);
}
