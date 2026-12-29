package com.clawpet.service.impl;

import com.clawpet.common.BusinessException;
import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.AdoptApplicationMapper;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.service.AdoptEventService;
import com.clawpet.service.BlacklistService;
import com.clawpet.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
class AdoptServiceImplTest {

    @Mock
    private AdoptApplicationMapper applicationMapper;
    @Mock
    private AdoptRecordMapper adoptRecordMapper;
    @Mock
    private PetInfoMapper petInfoMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private NotificationService notificationService;
    @Mock
    private AdoptEventService eventService;
    @Mock
    private BlacklistService blacklistService;

    private AdoptServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdoptServiceImpl(applicationMapper, adoptRecordMapper, petInfoMapper, userMapper,
                notificationService, eventService, blacklistService);
    }

    @Test
    void apply_把表单电话和地址映射到持久化字段() {
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setName("小白");
        pet.setStatus("available");
        when(petInfoMapper.selectById(1L)).thenReturn(pet);
        when(petInfoMapper.updateStatusIfCurrent(1L, "available", "adopting")).thenReturn(1);
        when(userMapper.selectList(any())).thenReturn(List.of());

        AdoptApplication app = new AdoptApplication();
        app.setPetId(1L);
        app.setUserId(2L);
        app.setPhone("13800000000");
        app.setAddress("申请时填写的地址");
        app.setReason("有爱心");

        service.apply(app);

        ArgumentCaptor<AdoptApplication> captor = ArgumentCaptor.forClass(AdoptApplication.class);
        verify(applicationMapper).insert(captor.capture());
        assertThat(captor.getValue().getContactPhone()).isEqualTo("13800000000");
        assertThat(captor.getValue().getContactAddress()).isEqualTo("申请时填写的地址");
        assertThat(captor.getValue().getStatus()).isEqualTo("pending");
    }

    @Test
    void 详情优先展示申请快照而不是用户当前资料() {
        AdoptApplication app = new AdoptApplication();
        app.setId(10L);
        app.setPetId(1L);
        app.setUserId(2L);
        app.setContactPhone("13800000000");
        app.setContactAddress("申请时的地址");
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setName("小白");
        User user = new User();
        user.setId(2L);
        user.setUsername("user");
        user.setPhone("13900000000");
        user.setAddress("后来改的地址");
        when(applicationMapper.selectById(10L)).thenReturn(app);
        when(petInfoMapper.selectById(1L)).thenReturn(pet);
        when(userMapper.selectById(2L)).thenReturn(user);

        AdoptApplication result = service.getById(10L);

        assertThat(result.getPhone()).isEqualTo("13800000000");
        assertThat(result.getAddress()).isEqualTo("申请时的地址");
    }

    @Test
    void apply_宠物非available时拒绝且不落申请() {
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setStatus("offline");
        when(petInfoMapper.selectById(1L)).thenReturn(pet);

        AdoptApplication app = new AdoptApplication();
        app.setPetId(1L);
        app.setUserId(2L);

        assertThatThrownBy(() -> service.apply(app))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可申请");
        verify(applicationMapper, never()).insert(any(AdoptApplication.class));
        verify(eventService, never()).record(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void apply_条件更新失败时返回冲突且不落申请() {
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setStatus("available");
        when(petInfoMapper.selectById(1L)).thenReturn(pet);
        when(petInfoMapper.updateStatusIfCurrent(1L, "available", "adopting")).thenReturn(0);

        AdoptApplication app = new AdoptApplication();
        app.setPetId(1L);
        app.setUserId(2L);

        assertThatThrownBy(() -> service.apply(app))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("占用");
        verify(applicationMapper, never()).insert(any(AdoptApplication.class));
    }

    @Test
    void review_通过时保持预占并等待签署协议不直接创建记录() {
        AdoptApplication app = new AdoptApplication();
        app.setId(10L);
        app.setPetId(1L);
        app.setUserId(2L);
        app.setStatus("pending");
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setName("小白");
        pet.setStatus("adopting");
        when(applicationMapper.selectById(10L)).thenReturn(app);
        when(applicationMapper.reviewIfPending(any(), any(), any(), any(), any())).thenReturn(1);
        when(petInfoMapper.selectById(1L)).thenReturn(pet);

        service.review(10L, "approved", null, 1L);

        verify(adoptRecordMapper, never()).insert(any(AdoptRecord.class));
        verify(petInfoMapper, never()).updateStatusIfCurrent(1L, "adopting", "adopted");
        verify(eventService).record(10L, 1L, 2L, "APPROVED", "pending", "approved", 1L, "审核通过");
    }

    @Test
    void apply_黑名单用户禁止提交申请() {
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setStatus("available");
        when(petInfoMapper.selectById(1L)).thenReturn(pet);
        when(blacklistService.isBlacklisted(2L)).thenReturn(true);
        AdoptApplication app = new AdoptApplication();
        app.setPetId(1L);
        app.setUserId(2L);

        assertThatThrownBy(() -> service.apply(app))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("黑名单");
        verify(applicationMapper, never()).insert(any(AdoptApplication.class));
    }

    @Test
    void cancel_置为cancelled并释放宠物() {
        AdoptApplication app = new AdoptApplication();
        app.setId(10L);
        app.setPetId(1L);
        app.setUserId(2L);
        app.setStatus("pending");
        when(applicationMapper.selectById(10L)).thenReturn(app);
        when(applicationMapper.cancelIfPending(10L)).thenReturn(1);
        when(petInfoMapper.updateStatusIfCurrent(1L, "adopting", "available")).thenReturn(1);

        service.cancel(10L, 2L);

        verify(eventService).record(10L, 1L, 2L, "CANCELLED", "pending", "cancelled", 2L, "用户取消申请");
    }

    @Test
    void expirePending_释放超时申请() {
        AdoptApplication app = new AdoptApplication();
        app.setId(10L);
        app.setPetId(1L);
        app.setUserId(2L);
        app.setStatus("pending");
        when(applicationMapper.selectList(any())).thenReturn(List.of(app));
        when(applicationMapper.expireIfPending(10L)).thenReturn(1);
        when(petInfoMapper.updateStatusIfCurrent(1L, "adopting", "available")).thenReturn(1);

        int count = service.expirePending(7);

        assertThat(count).isEqualTo(1);
        verify(eventService).record(10L, 1L, 2L, "EXPIRED", "pending", "expired", 0L, "超时未审核，系统自动过期");
    }

    @Test
    void review_拒绝时必须填写原因且状态白名单() {
        assertThatThrownBy(() -> service.review(10L, "unknown", null, 1L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("审核结果");
        assertThatThrownBy(() -> service.review(10L, "rejected", "   ", 1L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("拒绝原因");
        verify(applicationMapper, never()).updateById(any(AdoptApplication.class));
    }
}
