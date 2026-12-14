package org.dromara.web.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.dromara.common.mybatis.core.domain.BaseEntity;

import java.io.Serial;

/**
 * 桌游设计者云端草稿 designer_draft。
 *
 * <p>替代原设计工作台「刷新即走」的内存草案，按 user_id 隔离。
 *
 * @author dicego
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("designer_draft")
public class DesignerDraftEntity extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 所属设计者 user_id */
    private Long userId;

    /** 草稿名称 */
    private String name;

    /** 游戏文档文本（YAML） */
    private String gameText;

    /** 模拟配置文本 */
    private String configText;

    /** 删除标志（0存在 1删除） */
    @TableLogic
    private String delFlag;
}
