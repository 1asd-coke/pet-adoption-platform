package com.clawpet.config;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.databind.jsontype.PolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Redis 配置 - 配置 RedisTemplate 序列化、缓存管理器（含 TTL 策略）
 */
@Configuration
@EnableCaching
public class RedisConfig {

    /**
     * RedisTemplate 配置，用于手动操作 Redis
     */
    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory factory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(factory);

        Jackson2JsonRedisSerializer<Object> serializer = jacksonSerializer();

        // key 使用 String 序列化
        template.setKeySerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        // value 使用 JSON 序列化
        template.setValueSerializer(serializer);
        template.setHashValueSerializer(serializer);

        template.afterPropertiesSet();
        return template;
    }

    /**
     * CacheManager 配置，用于 @Cacheable / @CacheEvict 注解
     * 为不同缓存区域设置不同的过期时间
     */
    @Bean
    public CacheManager cacheManager(RedisConnectionFactory factory) {
        // 默认 5 分钟过期
        RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(5))
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(jacksonSerializer()))
                .disableCachingNullValues();

        // 预定义的缓存名称及其 TTL
        Map<String, RedisCacheConfiguration> configMap = new HashMap<>();
        configMap.put("petList", defaultConfig);
        configMap.put("statsHome", defaultConfig);
        configMap.put("statsDashboard", defaultConfig);
        configMap.put("categoryList", defaultConfig.entryTtl(Duration.ofMinutes(30)));

        return RedisCacheManager.builder(factory)
                .cacheDefaults(defaultConfig)
                .withInitialCacheConfigurations(configMap)
                .build();
    }

    /**
     * 缓存序列化只允许项目实体/MyBatis-Plus 分页与 JDK 集合/时间类型，
     * 不再使用 LaissezFaireSubTypeValidator 允许任意类反序列化。
     */
    Jackson2JsonRedisSerializer<Object> jacksonSerializer() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.setVisibility(PropertyAccessor.ALL, JsonAutoDetect.Visibility.ANY);
        PolymorphicTypeValidator typeValidator = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType("com.clawpet.")
                .allowIfSubType("com.baomidou.mybatisplus.")
                .allowIfSubType("java.util.")
                .allowIfSubType("java.time.")
                .allowIfSubType("java.math.")
                .allowIfSubType("java.lang.Long")
                .allowIfSubType("java.lang.Integer")
                .allowIfSubType("java.lang.Double")
                .allowIfSubType("java.lang.Float")
                .allowIfSubType("java.lang.Short")
                .allowIfSubType("java.lang.Byte")
                .allowIfSubType("java.lang.Boolean")
                .allowIfSubType("java.lang.Character")
                .allowIfSubType("java.lang.String")
                .allowIfSubType("java.lang.Number")
                .build();
        mapper.activateDefaultTyping(typeValidator, ObjectMapper.DefaultTyping.NON_FINAL);
        // 支持 Java 8 日期类型
        mapper.registerModule(new JavaTimeModule());
        return new Jackson2JsonRedisSerializer<>(mapper, Object.class);
    }
}
