package org.dromara.root.domain.bo;

import lombok.Data;

/**
 * 入座请求：playerName + 可选的派系码（MARQUISE/EYRIE/ALLIANCE/VAGABOND）。
 * 派系即座位号，缺省时自动选第一个空派系；重复派系会被拒绝。
 */
@Data
public class RootSeatBO {
    private String playerName;
    /** 派系码，可选，大小写不敏感 */
    private String faction;
}
