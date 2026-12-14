package org.dromara.web.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.dromara.common.mybatis.core.mapper.BaseMapperPlus;
import org.dromara.web.domain.entity.DesignerAuditEntity;

/**
 * 桌游设计者审核日志 数据层。
 *
 * @author dicego
 */
@Mapper
public interface DesignerAuditMapper extends BaseMapperPlus<DesignerAuditEntity, DesignerAuditEntity> {
}
