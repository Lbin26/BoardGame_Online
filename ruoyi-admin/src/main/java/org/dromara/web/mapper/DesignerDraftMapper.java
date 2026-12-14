package org.dromara.web.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.dromara.common.mybatis.core.mapper.BaseMapperPlus;
import org.dromara.web.domain.entity.DesignerDraftEntity;

/**
 * 桌游设计者草稿 数据层。
 *
 * @author dicego
 */
@Mapper
public interface DesignerDraftMapper extends BaseMapperPlus<DesignerDraftEntity, DesignerDraftEntity> {
}
