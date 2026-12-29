package com.clawpet.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.PetCategory;
import com.clawpet.entity.PetInfo;
import com.clawpet.mapper.AdoptApplicationMapper;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.AdoptionStoryMapper;
import com.clawpet.mapper.FollowupRecordMapper;
import com.clawpet.mapper.NotificationMapper;
import com.clawpet.mapper.PetCategoryMapper;
import com.clawpet.mapper.PetCommentMapper;
import com.clawpet.mapper.PetFavoriteMapper;
import com.clawpet.mapper.PetImageMapper;
import com.clawpet.mapper.PetInfoMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PetServiceImplTest {

    @Mock
    private PetInfoMapper petInfoMapper;
    @Mock
    private PetCategoryMapper petCategoryMapper;
    @Mock
    private PetImageMapper petImageMapper;
    @Mock
    private PetCommentMapper petCommentMapper;
    @Mock
    private PetFavoriteMapper petFavoriteMapper;
    @Mock
    private AdoptApplicationMapper adoptApplicationMapper;
    @Mock
    private AdoptRecordMapper adoptRecordMapper;
    @Mock
    private FollowupRecordMapper followupRecordMapper;
    @Mock
    private AdoptionStoryMapper adoptionStoryMapper;
    @Mock
    private NotificationMapper notificationMapper;

    private PetServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PetServiceImpl(petInfoMapper, petCategoryMapper, petImageMapper, petCommentMapper,
                petFavoriteMapper, adoptApplicationMapper, adoptRecordMapper, followupRecordMapper,
                adoptionStoryMapper, notificationMapper);
    }

    @Test
    void 获取宠物详情原子递增浏览量且不回写整行() {
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setViewCount(4);
        when(petInfoMapper.selectById(1L)).thenReturn(pet);

        PetInfo result = service.getById(1L);

        assertEquals(5, result.getViewCount());
        verify(petInfoMapper).incrementViewCount(1L);
        verify(petInfoMapper, never()).updateById(any(PetInfo.class));
    }

    @Test
    void 删除宠物时级联清理记录回访故事与通知() {
        AdoptApplication app = new AdoptApplication();
        app.setId(10L);
        AdoptRecord record = new AdoptRecord();
        record.setId(20L);
        when(adoptApplicationMapper.selectList(any())).thenReturn(List.of(app));
        when(adoptRecordMapper.selectList(any())).thenReturn(List.of(record));

        service.delete(1L);

        verify(followupRecordMapper).delete(any());
        verify(adoptRecordMapper).delete(any());
        verify(adoptionStoryMapper).delete(any());
        verify(notificationMapper).delete(any());
        verify(petImageMapper).deleteByPetId(1L);
        verify(petCommentMapper).deleteByPetId(1L);
        verify(petFavoriteMapper).deleteByPetId(1L);
        verify(adoptApplicationMapper).deleteByPetId(1L);
        verify(petInfoMapper).deleteById(1L);
    }

    private static PetCategory category(long id, String status) {
        PetCategory c = new PetCategory();
        c.setId(id);
        c.setName("分类" + id);
        c.setStatus(status);
        return c;
    }

    @Test
    void 前台列表过滤禁用分类且指定禁用分类返回空页() {
        when(petCategoryMapper.selectList(any())).thenReturn(List.of(category(1L, "active")));

        Page<PetInfo> result = service.list(1, 10, 2L, null, null, null, null, false);

        assertEquals(0, result.getTotal());
        assertTrue(result.getRecords().isEmpty());
        verify(petInfoMapper, never()).selectPage(any(), any());
    }

    @Test
    void 全部分类禁用时前台列表返回空页() {
        when(petCategoryMapper.selectList(any())).thenReturn(List.of());

        Page<PetInfo> result = service.list(1, 10, null, null, null, null, null, false);

        assertEquals(0, result.getTotal());
        verify(petInfoMapper, never()).selectPage(any(), any());
    }

    @Test
    void 管理员可检索禁用分类下的宠物() {
        PetInfo pet = new PetInfo();
        pet.setId(9L);
        pet.setCategoryId(2L);
        Page<PetInfo> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(pet));
        when(petInfoMapper.selectPage(any(), any())).thenReturn(page);
        when(petCategoryMapper.selectById(2L)).thenReturn(category(2L, "disabled"));
        when(petImageMapper.selectList(any())).thenReturn(List.of());

        Page<PetInfo> result = service.list(1, 10, 2L, null, null, null, null, true);

        assertEquals(1, result.getTotal());
        assertEquals(1, result.getRecords().size());
        assertEquals(2L, result.getRecords().get(0).getCategoryId());
        verify(petInfoMapper).selectPage(any(), any());
    }
}
