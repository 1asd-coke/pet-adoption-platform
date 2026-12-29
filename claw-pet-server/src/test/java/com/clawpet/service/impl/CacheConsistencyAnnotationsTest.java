package com.clawpet.service.impl;

import com.clawpet.controller.UserController;
import org.junit.jupiter.api.Test;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 回归保护：所有影响首页/仪表盘统计或宠物/分类列表的写操作都必须声明清理缓存，
 * 避免统计缓存最长 5 分钟滞后或列表数据陈旧。
 */
class CacheConsistencyAnnotationsTest {

    private static Set<String> evictedCaches(Method method) {
        Set<String> caches = new HashSet<>();
        CacheEvict single = method.getAnnotation(CacheEvict.class);
        if (single != null) caches.addAll(Arrays.asList(single.value()));
        Caching caching = method.getAnnotation(Caching.class);
        if (caching != null) {
            for (CacheEvict evict : caching.evict()) {
                caches.addAll(Arrays.asList(evict.value()));
            }
        }
        return caches;
    }

    private static void assertEvicts(Class<?> type, String methodName, String... expected) {
        Method method = Arrays.stream(type.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow(() -> new AssertionError(type.getSimpleName() + "." + methodName + " 不存在"));
        assertThat(evictedCaches(method))
                .as(type.getSimpleName() + "." + methodName + " 清理的缓存")
                .contains(expected);
    }

    @Test
    void 统计相关写操作统一清理缓存() {
        for (String method : new String[]{"apply", "review", "delete", "cancel", "expirePending", "deleteByUserId"}) {
            assertEvicts(AdoptServiceImpl.class, method, "statsHome", "statsDashboard");
        }
        for (String method : new String[]{"create", "update", "delete", "updateStatus"}) {
            assertEvicts(PetServiceImpl.class, method, "petList", "statsHome", "statsDashboard");
        }
        for (String method : new String[]{"create", "update", "delete"}) {
            assertEvicts(CategoryServiceImpl.class, method, "categoryList", "statsDashboard");
        }
        for (String method : new String[]{"register", "deleteAccount"}) {
            assertEvicts(AuthServiceImpl.class, method, "statsHome", "statsDashboard");
        }
        assertEvicts(UserController.class, "deleteUser", "statsHome", "statsDashboard");
    }
}
