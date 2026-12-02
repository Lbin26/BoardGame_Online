package org.dromara.web.domain.vo;

import lombok.Data;

/**
 * 管理员后台：玩家搜索下拉项。
 */
@Data
public class AdminPlayerOptionVO {

    private Long userId;

    private String userName;

    private String nickName;
}
