package org.dromara.throne.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 骰面定义：数值到名称的映射，图标/颜色仅用于前端展示。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DiceFace(int value, String name, String icon, String color) {
}
