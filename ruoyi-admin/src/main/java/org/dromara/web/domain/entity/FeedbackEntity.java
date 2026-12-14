package org.dromara.web.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.dromara.common.mybatis.core.domain.BaseEntity;

import java.io.Serial;

/**
 * 用户意见反馈 dicego_feedback。
 *
 * <p>status：0 待管理员查看 / 1 已查看。提交人信息一律由后端取登录态，不接受前端传入。</p>
 *
 * @author dicego
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("dicego_feedback")
public class FeedbackEntity extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 提交人 user_id */
    private Long userId;

    /** 提交人账号 */
    private String userName;

    /** 提交人昵称 */
    private String nickName;

    /** 意见内容 */
    private String content;

    /** 0 待查看 1 已查看 */
    private Integer status;

    /** 删除标志（0存在 1删除） */
    @TableLogic
    private String delFlag;
}
