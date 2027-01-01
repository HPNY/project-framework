package com.hpny.app.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * 创建/更新示例的入参。
 *
 * <p>不暴露 id、createdAt、updatedAt，避免客户端越权写入服务端生成字段。</p>
 */
@Getter
@Setter
public class ExampleRequest {

    @NotBlank(message = "名称不能为空")
    @Size(max = 64, message = "名称长度不能超过 64 个字符")
    private String name;

    @Size(max = 200, message = "描述长度不能超过 200 个字符")
    private String description;

    /** 是否启用；创建时为空按 true 处理，更新时为空保持原值。 */
    private Boolean enabled;
}
