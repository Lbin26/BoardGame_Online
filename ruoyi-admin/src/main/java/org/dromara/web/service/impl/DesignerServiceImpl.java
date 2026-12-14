package org.dromara.web.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.web.domain.bo.DesignerDraftBo;
import org.dromara.web.domain.bo.DesignerReviewBo;
import org.dromara.web.domain.bo.DesignerSubmissionBo;
import org.dromara.web.domain.entity.DesignerAuditEntity;
import org.dromara.web.domain.entity.DesignerDraftEntity;
import org.dromara.web.domain.entity.DesignerSubmissionEntity;
import org.dromara.web.domain.vo.DesignerAuditVo;
import org.dromara.web.domain.vo.DesignerDraftVo;
import org.dromara.web.domain.vo.DesignerSubmissionVo;
import org.dromara.web.mapper.DesignerAuditMapper;
import org.dromara.web.mapper.DesignerDraftMapper;
import org.dromara.web.mapper.DesignerSubmissionMapper;
import org.dromara.web.service.IDesignerService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 桌游设计工作台业务实现（所有登录用户可用，无身份门槛）。
 *
 * <p>核心约束：
 * <ol>
 *   <li>所有涉及当前用户数据的读写都用 LoginHelper.getUserId()，绝不信任前端传来的 user_id。</li>
 *   <li>审核操作 @Transactional，保证「状态 + 日志」原子。</li>
 * </ol>
 *
 * @author dicego
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DesignerServiceImpl implements IDesignerService {

    private static final String ST_PENDING = "PENDING";
    private static final String ST_APPROVED = "APPROVED";
    private static final String ST_REJECTED = "REJECTED";

    private static final String BIZ_WORK = "WORK";
    private static final String ACT_APPROVE = "APPROVE";
    private static final String ACT_REJECT = "REJECT";

    private final DesignerSubmissionMapper submissionMapper;
    private final DesignerDraftMapper draftMapper;
    private final DesignerAuditMapper auditMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submitWork(DesignerSubmissionBo bo) {
        Long userId = LoginHelper.getUserId();
        DesignerSubmissionEntity entity = new DesignerSubmissionEntity();
        entity.setUserId(userId);
        entity.setWorkName(bo.workName().trim());
        entity.setDescription(bo.description());
        entity.setGameText(bo.gameText());
        entity.setFileOssId(bo.fileOssId());
        entity.setFileName(bo.fileName());
        entity.setPosterOssId(bo.posterOssId());
        entity.setPosterName(bo.posterName());
        entity.setStatus(ST_PENDING);
        submissionMapper.insert(entity);
        log.info("用户 {} 投稿作品: {}", userId, entity.getWorkName());
    }

    @Override
    public List<DesignerSubmissionVo> listMyWorks() {
        Long userId = LoginHelper.getUserId();
        var q = Wrappers.lambdaQuery(DesignerSubmissionEntity.class)
            .eq(DesignerSubmissionEntity::getUserId, userId)
            .orderByDesc(DesignerSubmissionEntity::getCreateTime);
        return submissionMapper.selectList(q).stream().map(this::toSubmissionVo).toList();
    }

    @Override
    public List<DesignerSubmissionVo> listAllWorks(String status) {
        var q = Wrappers.lambdaQuery(DesignerSubmissionEntity.class)
            .eq(status != null && !status.isBlank(), DesignerSubmissionEntity::getStatus, status)
            .orderByDesc(DesignerSubmissionEntity::getCreateTime);
        return submissionMapper.selectList(q).stream().map(this::toSubmissionVo).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reviewWork(Long submissionId, DesignerReviewBo bo) {
        DesignerSubmissionEntity work = submissionMapper.selectById(submissionId);
        if (work == null || !ST_PENDING.equals(work.getStatus())) {
            throw new ServiceException("投稿不存在或已处理");
        }
        boolean approve = Boolean.TRUE.equals(bo.approve());
        Long reviewer = LoginHelper.getUserId();
        work.setStatus(approve ? ST_APPROVED : ST_REJECTED);
        work.setReviewNote(bo.note());
        work.setReviewBy(reviewer);
        work.setReviewTime(LocalDateTime.now());
        submissionMapper.updateById(work);
        writeAudit(BIZ_WORK, work.getId(), work.getWorkName(), work.getUserId(),
            approve ? ACT_APPROVE : ACT_REJECT, bo.note(), reviewer);
        log.info("审核作品投稿: submissionId={}, approve={}, reviewer={}", submissionId, approve, reviewer);
    }

    @Override
    public List<DesignerAuditVo> listAudits(String bizType) {
        var q = Wrappers.lambdaQuery(DesignerAuditEntity.class)
            .eq(bizType != null && !bizType.isBlank(), DesignerAuditEntity::getBizType, bizType)
            .orderByDesc(DesignerAuditEntity::getCreateTime);
        return auditMapper.selectList(q).stream()
            .map(e -> BeanUtil.copyProperties(e, DesignerAuditVo.class)).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long saveDraft(DesignerDraftBo bo) {
        Long userId = LoginHelper.getUserId();
        DesignerDraftEntity entity = bo.id() == null ? new DesignerDraftEntity() : draftMapper.selectById(bo.id());
        if (entity != null && entity.getId() != null && !userId.equals(entity.getUserId())) {
            throw new ServiceException("无权修改此草稿");
        }
        if (entity == null) {
            entity = new DesignerDraftEntity();
        }
        entity.setUserId(userId);
        entity.setName(bo.name().trim());
        entity.setGameText(bo.gameText());
        entity.setConfigText(bo.configText());
        if (entity.getId() == null) {
            draftMapper.insert(entity);
        } else {
            draftMapper.updateById(entity);
        }
        return entity.getId();
    }

    @Override
    public List<DesignerDraftVo> listDrafts() {
        Long userId = LoginHelper.getUserId();
        var q = Wrappers.lambdaQuery(DesignerDraftEntity.class)
            .eq(DesignerDraftEntity::getUserId, userId)
            .orderByDesc(DesignerDraftEntity::getUpdateTime);
        // 列表不返回正文：只映射需要的字段
        return draftMapper.selectList(q).stream().map(e -> {
            DesignerDraftVo vo = new DesignerDraftVo();
            vo.setId(e.getId());
            vo.setName(e.getName());
            vo.setUpdateTime(e.getUpdateTime());
            return vo;
        }).toList();
    }

    @Override
    public DesignerDraftEntity getDraft(Long draftId) {
        DesignerDraftEntity entity = draftMapper.selectById(draftId);
        if (entity == null || !LoginHelper.getUserId().equals(entity.getUserId())) {
            throw new ServiceException("草稿不存在或无权访问");
        }
        return entity;
    }

    @Override
    public void deleteDraft(Long draftId) {
        DesignerDraftEntity entity = draftMapper.selectById(draftId);
        if (entity == null || !LoginHelper.getUserId().equals(entity.getUserId())) {
            throw new ServiceException("草稿不存在或无权访问");
        }
        draftMapper.deleteById(draftId);
    }

    /* ==================== 内部方法 ==================== */

    private void writeAudit(String bizType, Long bizId, String targetName, Long userId,
                            String action, String note, Long reviewer) {
        DesignerAuditEntity audit = new DesignerAuditEntity();
        audit.setBizType(bizType);
        audit.setBizId(bizId);
        audit.setTargetName(targetName);
        audit.setUserId(userId);
        audit.setAction(action);
        audit.setNote(note);
        audit.setReviewBy(reviewer);
        auditMapper.insert(audit);
    }

    private DesignerSubmissionVo toSubmissionVo(DesignerSubmissionEntity e) {
        DesignerSubmissionVo vo = new DesignerSubmissionVo();
        BeanUtil.copyProperties(e, vo);
        if (e.getFileOssId() != null) {
            vo.setFileUrl("/api/designer-file/" + e.getFileOssId());
        }
        if (e.getPosterOssId() != null) {
            vo.setPosterUrl("/api/designer-file/poster/" + e.getPosterOssId());
        }
        return vo;
    }
}
