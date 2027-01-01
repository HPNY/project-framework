package com.hpny.app.mapper;

import com.hpny.app.model.Example;
import com.hpny.app.web.ExampleRequest;
import com.hpny.app.web.ExampleView;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 示例对象映射：Web 入参/响应 DTO 与领域模型互转。
 *
 * <p>使用 MapStruct 在编译期生成实现，并依赖根 POM 统一配置的 Lombok + MapStruct 注解处理器顺序；
 * 生成的实现类通过 {@code componentModel = "spring"} 注册为 Spring Bean。</p>
 */
@Mapper(componentModel = "spring")
public interface ExampleMapper {

    /**
     * 入参转实体；id 与时间字段由 Service 统一生成，不允许客户端通过请求体传入。
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    Example toEntity(ExampleRequest request);

    /**
     * 实体转响应视图。
     */
    ExampleView toView(Example example);
}
