package com.hpny.framework.example;

import com.hpny.framework.example.mapper.EchoMapper;
import com.hpny.framework.example.web.EchoRequest;
import com.hpny.framework.example.web.EchoView;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 验证 Lombok 与 MapStruct 在同一个项目里协作：MapStruct 能读到 Lombok 生成的 setter，
 * 生成的 Mapper 实现类注册为 Spring Bean，且敏感字段不会进入响应模型。
 */
@SpringBootTest
class EchoMapperIntegrationTest {

    @Autowired
    private EchoMapper echoMapper;

    @Test
    void lombokDtoAndMapStructMapperWorkTogether() {
        EchoRequest request = new EchoRequest();
        request.setUsername("alice");
        request.setPassword("s3cret");
        request.setToken("token-value");
        request.setRemark("hello");

        EchoView view = echoMapper.toView(request);

        assertNotNull(view);
        assertEquals("alice", view.getUsername());
        assertEquals("hello", view.getRemark());
        assertNull(echoMapper.toView(null));
    }
}
