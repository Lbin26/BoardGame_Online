package org.dromara.web.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.dromara.common.mybatis.core.mapper.BaseMapperPlus;
import org.dromara.web.domain.entity.DesignerSubmissionEntity;

/**
 * 桌游设计者作品投稿 数据层。
 *
 * @author dicego
 */
@Mapper
public interface DesignerSubmissionMapper extends BaseMapperPlus<DesignerSubmissionEntity, DesignerSubmissionEntity> {
}
