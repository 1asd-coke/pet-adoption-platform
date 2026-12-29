package com.clawpet.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * 生产环境启动守卫：启用 prod profile 时必须配置足够长的 JWT_SECRET，
 * 避免误用随机密钥导致重启后全部登录态失效或弱密钥风险。
 */
@Component
public class JwtSecretGuard {

    @Value("${spring.profiles.active:}")
    private String activeProfiles;

    @Value("${jwt.secret:}")
    private String jwtSecret;

    @Value("${app.jwt.require-secret:false}")
    private boolean requireSecret;

    @PostConstruct
    public void check() {
        boolean production = requireSecret
                || (activeProfiles != null && activeProfiles.toLowerCase().contains("prod"));
        if (!production) {
            return;
        }
        if (jwtSecret == null || jwtSecret.isBlank() || jwtSecret.contains("${")
                || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("生产环境必须配置 JWT_SECRET（至少 32 字节）");
        }
    }
}
