package com.hpny.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 业务应用入口。
 *
 * <p>只扫描 {@code com.hpny.app} 包；统一响应、异常处理、脱敏日志、TraceId 等框架能力
 * 由 framework-spring-boot-starter 的自动装配提供，无需额外扫描框架包。</p>
 */
@SpringBootApplication
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
