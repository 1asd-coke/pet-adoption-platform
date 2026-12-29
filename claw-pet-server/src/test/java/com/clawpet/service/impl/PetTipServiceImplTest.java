package com.clawpet.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.PetTip;
import com.clawpet.mapper.PetTipMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PetTipServiceImplTest {

    @Mock
    private PetTipMapper tipMapper;

    private PetTipServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PetTipServiceImpl(tipMapper);
    }

    @Test
    void 公开列表返回分页数据() {
        Page<PetTip> page = new Page<>(1, 10, 1);
        PetTip tip = new PetTip();
        tip.setId(1L);
        tip.setTitle("驱虫");
        page.setRecords(List.of(tip));
        when(tipMapper.selectPage(any(), any())).thenReturn(page);

        Page<PetTip> result = service.listPublic(1, 10);

        assertThat(result.getRecords()).hasSize(1);
        assertThat(result.getRecords().get(0).getTitle()).isEqualTo("驱虫");
    }

    @Test
    void 详情新增更新与删除() {
        PetTip tip = new PetTip();
        tip.setId(1L);
        when(tipMapper.selectById(1L)).thenReturn(tip);
        assertThat(service.detail(1L)).isSameAs(tip);

        PetTip created = new PetTip();
        created.setTitle("新常识");
        created.setContent("内容");
        service.add(created);
        assertThat(created.getPublishDate()).isNotNull();
        assertThat(created.getSort()).isZero();
        verify(tipMapper).insert(created);

        PetTip preset = new PetTip();
        preset.setTitle("已带时间");
        preset.setPublishDate(LocalDateTime.of(2026, 1, 1, 0, 0));
        preset.setSort(5);
        service.add(preset);
        assertThat(preset.getSort()).isEqualTo(5);

        service.update(tip);
        verify(tipMapper).updateById(tip);

        service.delete(1L);
        verify(tipMapper).deleteById(1L);
    }
}
