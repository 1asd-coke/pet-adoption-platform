package com.clawpet.config;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.PetInfo;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RedisConfigTest {

    private final Jackson2JsonRedisSerializer<Object> serializer = new RedisConfig().jacksonSerializer();

    @Test
    void 缓存序列化可以往返实体和分页对象() {
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setName("小白");
        pet.setCategoryId(2L);
        pet.setStatus("available");
        pet.setCreatedAt(LocalDateTime.of(2026, 12, 29, 12, 0));
        pet.setImageUrls(List.of("/profile/pet/a.png"));

        Object petRoundTrip = serializer.deserialize(serializer.serialize(pet));
        assertThat(petRoundTrip).isInstanceOf(PetInfo.class);
        assertThat(((PetInfo) petRoundTrip).getName()).isEqualTo("小白");
        assertThat(((PetInfo) petRoundTrip).getImageUrls()).containsExactly("/profile/pet/a.png");

        Page<PetInfo> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(pet));
        Object pageRoundTrip = serializer.deserialize(serializer.serialize(page));
        assertThat(pageRoundTrip).isInstanceOf(Page.class);
        assertThat(((Page<?>) pageRoundTrip).getRecords()).hasSize(1);

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("availableCount", 15L);
        stats.put("names", List.of("小白"));
        Object statsRoundTrip = serializer.deserialize(serializer.serialize(stats));
        assertThat(statsRoundTrip).isInstanceOf(Map.class);
        assertThat(((Map<?, ?>) statsRoundTrip).get("availableCount")).isEqualTo(15L);
    }

    @Test
    void 缓存反序列化拒绝非白名单类型() {
        byte[] malicious = "{\"@class\":\"java.lang.Runtime\"}".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> serializer.deserialize(malicious))
                .isInstanceOf(Exception.class);
    }
}
