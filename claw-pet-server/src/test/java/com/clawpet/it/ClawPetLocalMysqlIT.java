package com.clawpet.it;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 本地 MySQL + Redis 集成测试（无 Docker 环境下的等价验证）：
 * 使用独立测试库（如 claw_pet_phase2_it）与临时 Redis 运行，
 * 通过 -Dit.local=true 及 it.db.url / it.db.username / it.db.password / it.redis.host / it.redis.port 启用。
 */
@EnabledIfSystemProperty(named = "it.local", matches = "true")
class ClawPetLocalMysqlIT extends AbstractClawPetIT {

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getProperty("it.db.url",
                "jdbc:mysql://localhost:3306/claw_pet_phase2_it?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"));
        registry.add("spring.datasource.username", () -> System.getProperty("it.db.username", "root"));
        registry.add("spring.datasource.password", () -> System.getProperty("it.db.password",
                System.getenv().getOrDefault("DB_PASSWORD", "")));
        registry.add("spring.data.redis.host", () -> System.getProperty("it.redis.host", "localhost"));
        registry.add("spring.data.redis.port", () -> System.getProperty("it.redis.port", "6379"));
    }
}
