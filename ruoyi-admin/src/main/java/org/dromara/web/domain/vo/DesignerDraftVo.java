package org.dromara.web.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 草稿列表项。列表不含 game_text/config_text 全文，编辑时按 id 单独取。
 *
 * @author dicego
 */
@Data
public class DesignerDraftVo {

    private Long id;

    private String name;

    private LocalDateTime updateTime;
}
