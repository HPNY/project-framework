package com.hpny.framework.example.web;

import lombok.Getter;
import lombok.Setter;

/**
 * 演示用响应模型：访问器由 Lombok 生成，MapStruct 映射时依赖这些生成的方法。
 *
 * <p>刻意不包含 {@code password} / {@code token} 字段，映射结果天然不会把敏感字段带进响应。</p>
 */
@Getter
@Setter
public class EchoView {

    private String username;

    private String remark;
}
