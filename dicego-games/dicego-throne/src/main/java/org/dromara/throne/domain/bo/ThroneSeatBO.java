package org.dromara.throne.domain.bo;

import lombok.Data;

/** 入座/起身请求。seatNo 可选，缺省自动补最小空位。 */
@Data
public class ThroneSeatBO {
    private String playerName;
    private Integer seatNo;
}
