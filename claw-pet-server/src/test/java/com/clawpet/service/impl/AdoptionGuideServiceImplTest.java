package com.clawpet.service.impl;

import com.clawpet.entity.AdoptionGuide;
import com.clawpet.mapper.AdoptionGuideMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdoptionGuideServiceImplTest {

    @Mock
    private AdoptionGuideMapper guideMapper;

    private AdoptionGuideServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdoptionGuideServiceImpl(guideMapper);
    }

    @Test
    void 列表查询返回全部章节() {
        AdoptionGuide guide = new AdoptionGuide();
        guide.setId(1L);
        guide.setTitle("领养须知");
        when(guideMapper.selectList(any())).thenReturn(List.of(guide));

        assertThat(service.list()).hasSize(1);
    }

    @Test
    void 更新时不存在或缺少主键则新增() {
        AdoptionGuide noId = new AdoptionGuide();
        noId.setTitle("新章节");
        noId.setContent("内容");
        service.update(noId);
        verify(guideMapper).insert(noId);

        AdoptionGuide missing = new AdoptionGuide();
        missing.setId(99L);
        when(guideMapper.selectById(99L)).thenReturn(null);
        service.update(missing);
        assertThat(missing.getId()).isNull();
        verify(guideMapper, org.mockito.Mockito.times(2)).insert(any(AdoptionGuide.class));
        verify(guideMapper, never()).updateById(any(AdoptionGuide.class));
    }

    @Test
    void 更新已存在章节与删除章节() {
        AdoptionGuide existing = new AdoptionGuide();
        existing.setId(1L);
        when(guideMapper.selectById(1L)).thenReturn(existing);
        AdoptionGuide req = new AdoptionGuide();
        req.setId(1L);
        req.setContent("新内容");

        service.update(req);
        verify(guideMapper).updateById(req);

        service.delete(1L);
        verify(guideMapper).deleteById(1L);
    }
}
