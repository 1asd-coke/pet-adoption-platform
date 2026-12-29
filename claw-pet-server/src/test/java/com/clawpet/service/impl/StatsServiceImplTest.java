package com.clawpet.service.impl;

import com.clawpet.dto.StatsDTO;
import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.PetCategory;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.AdoptApplicationMapper;
import com.clawpet.mapper.PetCategoryMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StatsServiceImplTest {

    @Mock
    private PetInfoMapper petInfoMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private PetCategoryMapper petCategoryMapper;
    @Mock
    private AdoptApplicationMapper adoptApplicationMapper;

    private StatsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new StatsServiceImpl(petInfoMapper, userMapper, petCategoryMapper, adoptApplicationMapper);
    }

    @Test
    void 首页统计汇总各状态数量() {
        when(petInfoMapper.selectCount(any())).thenReturn(15L, 12L, 2L, 1L);
        when(userMapper.selectCount(any())).thenReturn(4L);
        when(adoptApplicationMapper.selectCount(any())).thenReturn(3L);

        StatsDTO stats = service.getHomeStats();

        assertThat(stats.getPetCount()).isEqualTo(15L);
        assertThat(stats.getAvailableCount()).isEqualTo(12L);
        assertThat(stats.getAdoptingCount()).isEqualTo(2L);
        assertThat(stats.getAdoptedCount()).isEqualTo(1L);
        assertThat(stats.getUserCount()).isEqualTo(4L);
        assertThat(stats.getPendingCount()).isEqualTo(3L);
    }

    @Test
    void 仪表盘包含汇总分类趋势状态分布与最近申请() {
        PetCategory cat = new PetCategory();
        cat.setId(1L);
        cat.setName("猫咪");
        AdoptApplication app = new AdoptApplication();
        app.setId(10L);
        app.setPetId(1L);
        app.setUserId(2L);
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setName("奶糖");
        User user = new User();
        user.setId(2L);
        user.setUsername("user");
        user.setNickname("小用户");

        when(petInfoMapper.selectCount(any())).thenReturn(1L);
        when(userMapper.selectCount(any())).thenReturn(1L);
        when(adoptApplicationMapper.selectCount(any())).thenReturn(1L);
        when(petCategoryMapper.selectList(any())).thenReturn(List.of(cat));
        when(adoptApplicationMapper.selectList(any())).thenReturn(List.of(app));
        when(petInfoMapper.selectById(1L)).thenReturn(pet);
        when(userMapper.selectById(2L)).thenReturn(user);

        Map<String, Object> dashboard = service.getDashboardStats();

        assertThat(dashboard).containsKeys("summary", "categoryDistribution", "trendData",
                "statusDistribution", "recentApplications");
        assertThat((List<?>) dashboard.get("trendData")).hasSize(12);
        assertThat((List<?>) dashboard.get("categoryDistribution")).hasSize(1);
        assertThat(app.getPetName()).isEqualTo("奶糖");
        assertThat(app.getUserName()).isEqualTo("小用户");
    }
}
