package com.hpny.app.model;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 示例业务实体（内存示例，仅用于演示分层；真实项目可替换为 JPA/MyBatis 实体）。
 *
 * <p>入参校验在 Web 层 DTO 完成，实体本身不承担接口约束；id 与时间字段由 Service 生成，
 * 不接受客户端直接写入。</p>
 */
@Getter
@Setter
public class Example {

    /** 主键，由仓储生成。 */
    private Long id;

    /** 名称，业务上唯一。 */
    private String name;

    /** 描述，可为空。 */
    private String description;

    /** 是否启用；创建时未传默认 true。 */
    private Boolean enabled;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最近更新时间。 */
    private LocalDateTime updatedAt;

    /**
     * 浅拷贝。内存仓储在写入与读取时都做拷贝，避免调用方直接修改容器内的对象。
     */
    public Example copy() {
        Example copy = new Example();
        copy.setId(this.id);
        copy.setName(this.name);
        copy.setDescription(this.description);
        copy.setEnabled(this.enabled);
        copy.setCreatedAt(this.createdAt);
        copy.setUpdatedAt(this.updatedAt);
        return copy;
    }
}
