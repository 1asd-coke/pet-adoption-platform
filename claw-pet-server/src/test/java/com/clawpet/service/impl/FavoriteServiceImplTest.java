package com.clawpet.service.impl;

import com.clawpet.common.BusinessException;
import com.clawpet.entity.PetFavorite;
import com.clawpet.entity.PetImage;
import com.clawpet.entity.PetInfo;
import com.clawpet.mapper.PetFavoriteMapper;
import com.clawpet.mapper.PetImageMapper;
import com.clawpet.mapper.PetInfoMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FavoriteServiceImplTest {

    @Mock
    private PetFavoriteMapper favoriteMapper;
    @Mock
    private PetInfoMapper petInfoMapper;
    @Mock
    private PetImageMapper petImageMapper;

    private FavoriteServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new FavoriteServiceImpl(favoriteMapper, petInfoMapper, petImageMapper);
    }

    @Test
    void 收藏列表填充宠物信息与图片并跳过已删除宠物() {
        PetFavorite fav = new PetFavorite();
        fav.setId(1L);
        fav.setPetId(10L);
        fav.setUserId(2L);
        PetFavorite missing = new PetFavorite();
        missing.setId(2L);
        missing.setPetId(99L);
        missing.setUserId(2L);
        when(favoriteMapper.selectList(any())).thenReturn(List.of(fav, missing));
        PetInfo pet = new PetInfo();
        pet.setId(10L);
        pet.setName("奶糖");
        pet.setBreed("布偶");
        pet.setStatus("available");
        when(petInfoMapper.selectById(10L)).thenReturn(pet);
        when(petInfoMapper.selectById(99L)).thenReturn(null);
        PetImage img = new PetImage();
        img.setUrl("/profile/pet/a.jpg");
        when(petImageMapper.selectList(any())).thenReturn(List.of(img));

        List<PetFavorite> result = service.listByUser(2L);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getPetName()).isEqualTo("奶糖");
        assertThat(result.get(0).getBreed()).isEqualTo("布偶");
        assertThat(result.get(0).getPetStatus()).isEqualTo("available");
        assertThat(result.get(0).getPetImageUrls()).containsExactly("/profile/pet/a.jpg");
        assertThat(result.get(1).getPetName()).isNull();
    }

    @Test
    void 重复收藏返回冲突() {
        when(favoriteMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> service.add(2L, 10L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已收藏");
        verify(favoriteMapper, never()).insert(any(PetFavorite.class));
    }

    @Test
    void 首次收藏写入记录并支持取消与检查() {
        when(favoriteMapper.selectCount(any())).thenReturn(0L, 1L);

        service.add(2L, 10L);
        verify(favoriteMapper).insert(any(PetFavorite.class));

        assertThat(service.check(2L, 10L)).isTrue();

        service.remove(2L, 10L);
        verify(favoriteMapper).delete(any());

        service.deleteByUserId(2L);
        verify(favoriteMapper, org.mockito.Mockito.times(2)).delete(any());
    }
}
