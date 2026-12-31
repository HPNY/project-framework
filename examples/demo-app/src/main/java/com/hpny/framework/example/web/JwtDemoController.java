package com.hpny.framework.example.web;

import com.hpny.framework.logging.ApiLog;
import com.hpny.framework.security.JwtService;
import com.hpny.framework.web.ApiResponse;
import io.jsonwebtoken.Claims;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 演示 {@link JwtService} 的可 curl 端点。JWT 默认关闭，只有在
 * {@code framework.jwt.enabled=true} 且配置了合法密钥时才会注册本控制器。
 */
@RestController
@RequestMapping("/api/demo/jwt")
@ConditionalOnProperty(prefix = "framework.jwt", name = "enabled", havingValue = "true")
public class JwtDemoController {

    private final JwtService jwtService;

    public JwtDemoController(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    /**
     * 签发令牌：{@code curl -X POST "http://localhost:8080/api/demo/jwt/token?subject=alice"}。
     */
    @PostMapping("/token")
    @ApiLog
    public ApiResponse<Map<String, String>> issue(@RequestParam(name = "subject", defaultValue = "alice") String subject) {
        String token = jwtService.createToken(subject);
        return ApiResponse.success(Collections.singletonMap("token", token));
    }

    /**
     * 校验并解析令牌：{@code curl "http://localhost:8080/api/demo/jwt/verify?token=..."}；无效时由统一异常处理返回 401。
     */
    @GetMapping("/verify")
    @ApiLog
    public ApiResponse<Map<String, Object>> verify(@RequestParam("token") String token) {
        Claims claims = jwtService.parse(token);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("subject", claims.getSubject());
        result.put("issuer", claims.getIssuer());
        result.put("expiresAt", claims.getExpiration());
        return ApiResponse.success(result);
    }
}
