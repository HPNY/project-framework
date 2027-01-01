package com.hpny.app.web;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 示例响应视图。只包含允许返回给前端的字段，与领域模型解耦。
 */
@Getter
@Setter
public class ExampleView {

    private Long id;

    private String name;

    private String description;

    private Boolean enabled;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updatedAt;
}
