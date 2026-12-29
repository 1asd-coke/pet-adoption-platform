package com.clawpet.service.impl;

import com.clawpet.entity.AdoptionStory;
import com.clawpet.entity.FollowupRecord;
import com.clawpet.entity.PetImage;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.AdoptionStoryMapper;
import com.clawpet.mapper.FollowupRecordMapper;
import com.clawpet.mapper.PetImageMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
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
class AdoptionStoryServiceImplTest {

    @Mock
    private AdoptionStoryMapper storyMapper;
    @Mock
    private AdoptRecordMapper adoptRecordMapper;
    @Mock
    private FollowupRecordMapper followupRecordMapper;
    @Mock
    private PetInfoMapper petInfoMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private PetImageMapper petImageMapper;

    private AdoptionStoryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdoptionStoryServiceImpl(storyMapper, adoptRecordMapper, followupRecordMapper,
                petInfoMapper, userMapper, petImageMapper);
    }

    @Test
    void 公开故事不回显回访附件只使用宠物封面() {
        AdoptionStory story = new AdoptionStory();
        story.setId(5L);
        story.setRecordId(11L);
        story.setPetId(1L);
        story.setUserId(2L);
        story.setShowcase(1);
        FollowupRecord followup = new FollowupRecord();
        followup.setRecordId(11L);
        followup.setImages("[\"/profile/pet/private-followup.jpg\"]");
        followup.setFollowupTime(LocalDateTime.of(2026, 12, 1, 10, 0));
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setName("小白");
        PetImage cover = new PetImage();
        cover.setPetId(1L);
        cover.setUrl("/profile/pet/cover.jpg");
        cover.setIsCover(1);
        User user = new User();
        user.setId(2L);
        user.setNickname("领养人");

        when(storyMapper.selectList(any())).thenReturn(List.of(story));
        when(followupRecordMapper.selectOne(any())).thenReturn(followup);
        when(petImageMapper.selectList(any())).thenReturn(List.of(cover));
        when(petInfoMapper.selectById(1L)).thenReturn(pet);
        when(userMapper.selectById(2L)).thenReturn(user);

        List<AdoptionStory> result = service.listShowcase();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getImages()).containsExactly("/profile/pet/cover.jpg");
        assertThat(result.get(0).getFollowupTime()).isEqualTo("2026-12-01");
    }

    @Test
    void 按故事ID更新会校验归属并重置展示标记() {
        AdoptionStory story = new AdoptionStory();
        story.setId(5L);
        story.setRecordId(11L);
        story.setUserId(2L);
        story.setShowcase(1);
        story.setStory("旧内容");
        when(storyMapper.selectById(5L)).thenReturn(story);

        service.updateStory(2L, 5L, "新内容");

        assertThat(story.getStory()).isEqualTo("新内容");
        assertThat(story.getShowcase()).isEqualTo(0);
        verify(storyMapper).updateById(story);
    }
}
