package org.dromara.web.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.dromara.common.mybatis.core.mapper.BaseMapperPlus;
import org.dromara.web.domain.entity.FeedbackEntity;
import org.dromara.web.domain.vo.FeedbackVo;

/**
 * 用户意见反馈 数据层。
 *
 * @author dicego
 */
@Mapper
public interface FeedbackMapper extends BaseMapperPlus<FeedbackEntity, FeedbackVo> {
}
