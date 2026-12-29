package com.clawpet.service.impl;

import com.clawpet.common.BusinessException;
import com.clawpet.entity.PetImage;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.entity.VisitAppointment;
import com.clawpet.mapper.PetImageMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.mapper.VisitAppointmentMapper;
import com.clawpet.service.AuditService;
import com.clawpet.service.BlacklistService;
import com.clawpet.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VisitAppointmentServiceImplTest {

    @Mock private VisitAppointmentMapper appointmentMapper;
    @Mock private PetInfoMapper petInfoMapper;
    @Mock private PetImageMapper petImageMapper;
    @Mock private UserMapper userMapper;
    @Mock private BlacklistService blacklistService;
    @Mock private NotificationService notificationService;
    @Mock private AuditService auditService;

    private VisitAppointmentServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new VisitAppointmentServiceImpl(appointmentMapper, petInfoMapper, petImageMapper,
                userMapper, blacklistService, notificationService, auditService);
    }

    private VisitAppointment validReq() {
        VisitAppointment req = new VisitAppointment();
        req.setPetId(1L);
        req.setVisitDate(LocalDate.now().plusDays(2));
        req.setTimeSlot("09:00-11:00");
        req.setVisitorName("张三");
        req.setPhone("13800000000");
        req.setNote("想先看看");
        return req;
    }

    @Test
    void 创建预约成功并记录审计() {
        when(blacklistService.isBlacklisted(2L)).thenReturn(false);
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setStatus("available");
        when(petInfoMapper.selectById(1L)).thenReturn(pet);
        when(appointmentMapper.selectCount(any())).thenReturn(0L);

        VisitAppointment saved = service.create(2L, validReq());

        assertThat(saved.getStatus()).isEqualTo("pending");
        assertThat(saved.getUserId()).isEqualTo(2L);
        verify(appointmentMapper).insert(any(VisitAppointment.class));
        verify(auditService).record(eq("APPLY_VISIT"), eq("VISIT_APPOINTMENT"), any(), any(), any());
    }

    @Test
    void 黑名单用户与非法参数被拒绝() {
        when(blacklistService.isBlacklisted(2L)).thenReturn(true);
        assertThatThrownBy(() -> service.create(2L, validReq()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("黑名单");

        when(blacklistService.isBlacklisted(3L)).thenReturn(false);
        VisitAppointment past = validReq();
        past.setVisitDate(LocalDate.now().minusDays(1));
        assertThatThrownBy(() -> service.create(3L, past))
                .isInstanceOf(BusinessException.class).hasMessageContaining("不能早于今天");

        VisitAppointment badPhone = validReq();
        badPhone.setPhone("12345");
        assertThatThrownBy(() -> service.create(3L, badPhone))
                .isInstanceOf(BusinessException.class).hasMessageContaining("手机号");

        VisitAppointment badSlot = validReq();
        badSlot.setTimeSlot("12:00-13:00");
        assertThatThrownBy(() -> service.create(3L, badSlot))
                .isInstanceOf(BusinessException.class).hasMessageContaining("时段");
    }

    @Test
    void 重复预约与时段满员返回冲突() {
        when(blacklistService.isBlacklisted(2L)).thenReturn(false);
        when(petInfoMapper.selectById(1L)).thenReturn(new PetInfo());
        when(appointmentMapper.selectCount(any())).thenReturn(1L, 0L);
        assertThatThrownBy(() -> service.create(2L, validReq()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("已有");

        when(appointmentMapper.selectCount(any())).thenReturn(0L, 3L);
        assertThatThrownBy(() -> service.create(2L, validReq()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("已满");
    }

    @Test
    void 取消预约校验归属与状态() {
        VisitAppointment item = new VisitAppointment();
        item.setId(5L);
        item.setUserId(2L);
        item.setStatus("pending");
        when(appointmentMapper.selectById(5L)).thenReturn(item);

        assertThatThrownBy(() -> service.cancel(5L, 3L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("无权");

        VisitAppointment cancelled = service.cancel(5L, 2L);
        assertThat(cancelled.getStatus()).isEqualTo("cancelled");
        verify(appointmentMapper).updateById(item);

        item.setStatus("completed");
        assertThatThrownBy(() -> service.cancel(5L, 2L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("不可取消");
    }

    @Test
    void 审核通过拒绝与完成并通知用户() {
        VisitAppointment item = new VisitAppointment();
        item.setId(6L);
        item.setUserId(2L);
        item.setVisitDate(LocalDate.now().plusDays(1));
        item.setTimeSlot("14:00-16:00");
        item.setStatus("pending");
        when(appointmentMapper.selectById(6L)).thenReturn(item);

        VisitAppointment approved = service.review(6L, "approved", "", 1L);
        assertThat(approved.getStatus()).isEqualTo("approved");
        assertThat(approved.getReviewedBy()).isEqualTo(1L);
        verify(notificationService).create(eq(2L), eq("VISIT_RESULT"), anyString(), anyString(), eq(6L));

        item.setStatus("approved");
        VisitAppointment completed = service.review(6L, "completed", "已到访", 1L);
        assertThat(completed.getStatus()).isEqualTo("completed");

        item.setStatus("completed");
        assertThatThrownBy(() -> service.review(6L, "rejected", "x", 1L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("不可执行");

        item.setStatus("pending");
        assertThatThrownBy(() -> service.review(6L, "rejected", " ", 1L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("原因");
        assertThatThrownBy(() -> service.review(6L, "bad", "x", 1L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("无效");
    }

    @Test
    void 时段余量与列表补全信息() {
        when(appointmentMapper.selectCount(any())).thenReturn(1L, 3L, 0L);
        List<Map<String, Object>> slots = service.slots(LocalDate.now().plusDays(1));
        assertThat(slots).hasSize(3);
        assertThat(slots.get(0).get("remaining")).isEqualTo(2L);
        assertThat(slots.get(0).get("available")).isEqualTo(true);
        assertThat(slots.get(1).get("available")).isEqualTo(false);

        VisitAppointment item = new VisitAppointment();
        item.setId(7L);
        item.setUserId(2L);
        item.setPetId(1L);
        when(appointmentMapper.selectList(any())).thenReturn(List.of(item));
        PetInfo pet = new PetInfo();
        pet.setId(1L);
        pet.setName("奶糖");
        when(petInfoMapper.selectById(1L)).thenReturn(pet);
        PetImage img = new PetImage();
        img.setUrl("/profile/pet/a.jpg");
        when(petImageMapper.selectList(any())).thenReturn(List.of(img));
        User user = new User();
        user.setUsername("user");
        user.setNickname("用户");
        when(userMapper.selectById(2L)).thenReturn(user);

        List<VisitAppointment> list = service.listByUser(2L);
        assertThat(list.get(0).getPetName()).isEqualTo("奶糖");
        assertThat(list.get(0).getPetCover()).isEqualTo("/profile/pet/a.jpg");
        assertThat(list.get(0).getNickname()).isEqualTo("用户");
    }

    @Test
    void 取消不存在或重复取消不会误更新() {
        when(appointmentMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> service.cancel(99L, 2L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("不存在");
        verify(appointmentMapper, never()).updateById(any(VisitAppointment.class));
        verify(auditService, never()).record(anyString(), anyString(), anyLong(), any(), any());
    }
}
