package org.dromara.web.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.system.api.model.LoginUser;
import org.dromara.web.domain.bo.FeedbackBo;
import org.dromara.web.domain.entity.FeedbackEntity;
import org.dromara.web.domain.vo.FeedbackVo;
import org.dromara.web.mapper.FeedbackMapper;
import org.dromara.web.service.IFeedbackService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户意见反馈业务实现。
 *
 * <p>提交人身份取 LoginHelper 登录态，绝不信任前端传入；列表按 user_id 隔离，
 * 管理员视角由 Controller 做超管鉴权后才调用 listAll。</p>
 *
 * @author dicego
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FeedbackServiceImpl implements IFeedbackService {

    private static final int STATUS_PENDING = 0;
    private static final int STATUS_HANDLED = 1;

    private final FeedbackMapper feedbackMapper;

    @Override
    public void submit(FeedbackBo bo) {
        LoginUser loginUser = LoginHelper.getLoginUser();
        if (loginUser == null || loginUser.getUserId() == null) {
            throw new ServiceException("请先登录再提交意见");
        }
        FeedbackEntity entity = new FeedbackEntity();
        entity.setUserId(loginUser.getUserId());
        entity.setUserName(loginUser.getUsername());
        entity.setNickName(loginUser.getNickname());
        entity.setContent(bo.content().trim());
        entity.setStatus(STATUS_PENDING);
        feedbackMapper.insert(entity);
        log.info("用户 {} 提交意见，id={}", loginUser.getUserId(), entity.getId());
    }

    @Override
    public List<FeedbackVo> listMine() {
        Long userId = LoginHelper.getUserId();
        var q = Wrappers.lambdaQuery(FeedbackEntity.class)
            .eq(FeedbackEntity::getUserId, userId)
            .orderByDesc(FeedbackEntity::getCreateTime);
        return feedbackMapper.selectList(q).stream().map(this::toVo).toList();
    }

    @Override
    public List<FeedbackVo> listAll(String status) {
        Integer statusValue = null;
        if (status != null && !status.isBlank()) {
            try {
                statusValue = Integer.valueOf(status.trim());
            } catch (NumberFormatException e) {
                statusValue = null;
            }
        }
        var q = Wrappers.lambdaQuery(FeedbackEntity.class)
            .eq(statusValue != null, FeedbackEntity::getStatus, statusValue)
            .orderByDesc(FeedbackEntity::getCreateTime);
        return feedbackMapper.selectList(q).stream().map(this::toVo).toList();
    }

    /** 手动拷贝 VO：本模块未注册 MapStruct 转换器，不能用 selectVoList */
    private FeedbackVo toVo(FeedbackEntity entity) {
        return BeanUtil.copyProperties(entity, FeedbackVo.class);
    }

    @Override
    public void handle(Long id) {
        var q = Wrappers.lambdaUpdate(FeedbackEntity.class)
            .eq(FeedbackEntity::getId, id)
            .set(FeedbackEntity::getStatus, STATUS_HANDLED)
            .set(FeedbackEntity::getUpdateTime, LocalDateTime.now());
        feedbackMapper.update(q);
    }

    @Override
    public void handleAll() {
        var q = Wrappers.lambdaUpdate(FeedbackEntity.class)
            .eq(FeedbackEntity::getStatus, STATUS_PENDING)
            .set(FeedbackEntity::getStatus, STATUS_HANDLED)
            .set(FeedbackEntity::getUpdateTime, LocalDateTime.now());
        feedbackMapper.update(q);
    }
}
