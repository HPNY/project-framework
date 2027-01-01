package com.hpny.app.web;

import com.hpny.framework.web.ApiResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统信息接口：返回应用名、版本与当前激活的 profile，供部署检查与联调使用。
 */
@RestController
@RequestMapping("/api/v1/system")
public class SystemController {

    private final Environment environment;
    private final String applicationName;
    private final String version;

    public SystemController(Environment environment,
                            @Value("${spring.application.name:project-application}") String applicationName,
                            @Value("${app.version:unknown}") String version) {
        this.environment = environment;
        this.applicationName = applicationName;
        this.version = version;
    }

    /**
     * GET /api/v1/system/info。version 来自 application.yml 中由 Maven 过滤的 {@code @project.version@}。
     */
    @GetMapping("/info")
    public ApiResponse<SystemInfoView> info() {
        String[] activeProfiles = environment.getActiveProfiles();
        String profile = activeProfiles.length > 0
                ? String.join(",", activeProfiles)
                : String.join(",", environment.getDefaultProfiles());
        return ApiResponse.success(new SystemInfoView(applicationName, version, profile));
    }

    /**
     * 系统信息响应。JSON 字段：name / version / profile。
     */
    public record SystemInfoView(String name, String version, String profile) {
    }
}
