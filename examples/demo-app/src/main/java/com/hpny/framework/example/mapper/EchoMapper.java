package com.hpny.framework.example.mapper;

import com.hpny.framework.example.web.EchoRequest;
import com.hpny.framework.example.web.EchoView;
import org.mapstruct.Mapper;

/**
 * 演示 MapStruct：{@code componentModel = "spring"} 让生成的实现类自动注册为 Spring Bean，
 * 可直接注入使用；映射会用到 {@link EchoView} 上由 Lombok 生成的 setter。
 */
@Mapper(componentModel = "spring")
public interface EchoMapper {

    EchoView toView(EchoRequest request);
}
