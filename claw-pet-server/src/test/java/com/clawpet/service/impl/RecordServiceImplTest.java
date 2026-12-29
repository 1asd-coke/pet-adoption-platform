package com.clawpet.service.impl;

import com.clawpet.common.BusinessException;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.FollowupRecord;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.FollowupRecordMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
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
class RecordServiceImplTest {

    @Mock
    private AdoptRecordMapper adoptRecordMapper;
    @Mock
    private FollowupRecordMapper followupRecordMapper;
    @Mock
    private PetInfoMapper petInfoMapper;
    @Mock
    private UserMapper userMapper;

    private RecordServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new RecordServiceImpl(adoptRecordMapper, followupRecordMapper, petInfoMapper, userMapper);
    }

    @Test
    void 回访记录不存在时拒绝插入孤儿数据() {
        FollowupRecord followup = new FollowupRecord();
        followup.setRecordId(999L);
        followup.setContent("一切正常");
        when(adoptRecordMapper.selectById(999L)).thenReturn(null);

        assertThatThrownBy(() -> service.addFollowup(followup))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("领养记录不存在");
        verify(followupRecordMapper, never()).insert(any(FollowupRecord.class));
    }

    @Test
    void 回访内容为空时拒绝() {
        FollowupRecord followup = new FollowupRecord();
        followup.setRecordId(1L);
        followup.setContent("   ");

        assertThatThrownBy(() -> service.addFollowup(followup))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("回访内容不能为空");
        verify(followupRecordMapper, never()).insert(any(FollowupRecord.class));
    }

    @Test
    void 合法回访补默认时间并标记记录已回访() {
        AdoptRecord record = new AdoptRecord();
        record.setId(1L);
        record.setFollowupStatus("pending");
        FollowupRecord followup = new FollowupRecord();
        followup.setRecordId(1L);
        followup.setContent("恢复良好");
        when(adoptRecordMapper.selectById(1L)).thenReturn(record);
        when(followupRecordMapper.selectList(any())).thenReturn(List.of());

        service.addFollowup(followup);

        assertThat(followup.getFollowupTime()).isNotNull();
        assertThat(record.getFollowupStatus()).isEqualTo("done");
        verify(followupRecordMapper).insert(followup);
        verify(adoptRecordMapper).updateById(record);
    }
}
