package com.clawpet.service.impl;

import com.clawpet.common.BusinessException;
import com.clawpet.entity.PetCategory;
import com.clawpet.mapper.PetCategoryMapper;
import com.clawpet.mapper.PetInfoMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CategoryServiceImplTest {

    @Mock
    private PetCategoryMapper categoryMapper;
    @Mock
    private PetInfoMapper petInfoMapper;

    private CategoryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CategoryServiceImpl(categoryMapper, petInfoMapper);
    }

    @Test
    void 分类下仍有宠物时禁止删除() {
        PetCategory category = new PetCategory();
        category.setId(3L);
        when(categoryMapper.selectById(3L)).thenReturn(category);
        when(petInfoMapper.selectCount(any())).thenReturn(2L);

        assertThatThrownBy(() -> service.delete(3L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("还有 2 只宠物");
        verify(categoryMapper, never()).deleteById(3L);
    }

    @Test
    void 分类不存在时返回未找到() {
        when(categoryMapper.selectById(99L)).thenReturn(null);

        assertThatThrownBy(() -> service.delete(99L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("分类不存在");
        verify(categoryMapper, never()).deleteById(99L);
    }

    @Test
    void 空分类允许删除() {
        PetCategory category = new PetCategory();
        category.setId(3L);
        when(categoryMapper.selectById(3L)).thenReturn(category);
        when(petInfoMapper.selectCount(any())).thenReturn(0L);

        service.delete(3L);

        verify(categoryMapper).deleteById(3L);
    }
}
