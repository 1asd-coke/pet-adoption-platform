package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
import com.clawpet.service.VisitAppointmentService;
import com.clawpet.util.PageLimits;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class VisitAppointmentServiceImpl implements VisitAppointmentService {

    private static final List<String> SLOTS = List.of("09:00-11:00", "14:00-16:00", "16:00-18:00");
    private static final int SLOT_CAPACITY = 3;
    private static final int MAX_DAYS_AHEAD = 30;
    private static final Pattern PHONE = Pattern.compile("^1[3-9]\\d{9}$");
    private static final Set<String> ADMIN_STATUSES = Set.of("approved", "rejected", "completed");

    private final VisitAppointmentMapper appointmentMapper;
    private final PetInfoMapper petInfoMapper;
    private final PetImageMapper petImageMapper;
    private final UserMapper userMapper;
    private final BlacklistService blacklistService;
    private final NotificationService notificationService;
    private final AuditService auditService;

    public VisitAppointmentServiceImpl(VisitAppointmentMapper appointmentMapper,
                                       PetInfoMapper petInfoMapper,
                                       PetImageMapper petImageMapper,
                                       UserMapper userMapper,
                                       BlacklistService blacklistService,
                                       NotificationService notificationService,
                                       AuditService auditService) {
        this.appointmentMapper = appointmentMapper;
        this.petInfoMapper = petInfoMapper;
        this.petImageMapper = petImageMapper;
        this.userMapper = userMapper;
        this.blacklistService = blacklistService;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    @Override
    @Transactional
    public VisitAppointment create(Long userId, VisitAppointment req) {
        if (req == null) throw BusinessException.badRequest("预约信息不能为空");
        if (blacklistService.isBlacklisted(userId)) {
            throw BusinessException.forbidden("已被列入领养黑名单，暂不能预约探访");
        }
        LocalDate date = req.getVisitDate();
        if (date == null) throw BusinessException.badRequest("请选择到访日期");
        LocalDate today = LocalDate.now();
        if (date.isBefore(today)) throw BusinessException.badRequest("到访日期不能早于今天");
        if (date.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw BusinessException.badRequest("仅支持预约未来 " + MAX_DAYS_AHEAD + " 天内的探访");
        }
        String slot = trim(req.getTimeSlot());
        if (!SLOTS.contains(slot)) throw BusinessException.badRequest("请选择有效的到访时段");

        String visitorName = trim(req.getVisitorName());
        if (visitorName.length() < 2 || visitorName.length() > 50) {
            throw BusinessException.badRequest("到访人姓名长度需为 2-50 个字符");
        }
        String phone = trim(req.getPhone());
        if (!PHONE.matcher(phone).matches()) throw BusinessException.badRequest("请输入正确的手机号");
        String note = trim(req.getNote());
        if (note.length() > 500) throw BusinessException.badRequest("备注不能超过 500 个字符");

        Long petId = req.getPetId();
        if (petId != null) {
            PetInfo pet = petInfoMapper.selectById(petId);
            if (pet == null) throw BusinessException.notFound("意向宠物不存在");
            if ("adopted".equals(pet.getStatus()) || "offline".equals(pet.getStatus())) {
                throw BusinessException.badRequest("该宠物当前不可预约探访");
            }
        }

        Long duplicate = appointmentMapper.selectCount(new LambdaQueryWrapper<VisitAppointment>()
                .eq(VisitAppointment::getUserId, userId)
                .eq(VisitAppointment::getVisitDate, date)
                .eq(VisitAppointment::getTimeSlot, slot)
                .in(VisitAppointment::getStatus, List.of("pending", "approved")));
        if (duplicate != null && duplicate > 0) {
            throw BusinessException.conflict("您在该时段已有待确认或已通过的预约");
        }

        Long booked = appointmentMapper.selectCount(new LambdaQueryWrapper<VisitAppointment>()
                .eq(VisitAppointment::getVisitDate, date)
                .eq(VisitAppointment::getTimeSlot, slot)
                .in(VisitAppointment::getStatus, List.of("pending", "approved")));
        if (booked != null && booked >= SLOT_CAPACITY) {
            throw BusinessException.conflict("该时段预约已满，请选择其他时段");
        }

        VisitAppointment item = new VisitAppointment();
        item.setUserId(userId);
        item.setPetId(petId);
        item.setVisitDate(date);
        item.setTimeSlot(slot);
        item.setVisitorName(visitorName);
        item.setPhone(phone);
        item.setNote(note);
        item.setStatus("pending");
        appointmentMapper.insert(item);
        auditService.record("APPLY_VISIT", "VISIT_APPOINTMENT", item.getId(), null,
                Map.of("petId", petId == null ? 0 : petId, "visitDate", date.toString(), "timeSlot", slot));
        return item;
    }

    @Override
    public List<VisitAppointment> listByUser(Long userId) {
        List<VisitAppointment> list = appointmentMapper.selectList(new LambdaQueryWrapper<VisitAppointment>()
                .eq(VisitAppointment::getUserId, userId)
                .orderByDesc(VisitAppointment::getVisitDate)
                .orderByDesc(VisitAppointment::getId));
        for (VisitAppointment item : list) {
            enrich(item);
        }
        return list;
    }

    @Override
    @Transactional
    public VisitAppointment cancel(Long id, Long userId) {
        VisitAppointment item = appointmentMapper.selectById(id);
        if (item == null) throw BusinessException.notFound("预约不存在");
        if (!item.getUserId().equals(userId)) throw BusinessException.forbidden("无权取消该预约");
        if (!"pending".equals(item.getStatus()) && !"approved".equals(item.getStatus())) {
            throw BusinessException.badRequest("当前状态不可取消");
        }
        String before = item.getStatus();
        item.setStatus("cancelled");
        appointmentMapper.updateById(item);
        auditService.record("CANCEL_VISIT", "VISIT_APPOINTMENT", id,
                Map.of("status", before), Map.of("status", "cancelled"));
        return item;
    }

    @Override
    public List<Map<String, Object>> slots(LocalDate date) {
        LocalDate target = date == null ? LocalDate.now().plusDays(1) : date;
        List<Map<String, Object>> result = new ArrayList<>();
        for (String slot : SLOTS) {
            Long booked = appointmentMapper.selectCount(new LambdaQueryWrapper<VisitAppointment>()
                    .eq(VisitAppointment::getVisitDate, target)
                    .eq(VisitAppointment::getTimeSlot, slot)
                    .in(VisitAppointment::getStatus, List.of("pending", "approved")));
            long used = booked == null ? 0 : booked;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("slot", slot);
            row.put("capacity", SLOT_CAPACITY);
            row.put("booked", used);
            row.put("remaining", Math.max(0, SLOT_CAPACITY - used));
            row.put("available", used < SLOT_CAPACITY);
            result.add(row);
        }
        return result;
    }

    @Override
    public Page<VisitAppointment> listAdmin(int page, int size, String status) {
        Page<VisitAppointment> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        LambdaQueryWrapper<VisitAppointment> qw = new LambdaQueryWrapper<VisitAppointment>()
                .orderByDesc(VisitAppointment::getVisitDate)
                .orderByDesc(VisitAppointment::getId);
        if (StringUtils.hasText(status)) qw.eq(VisitAppointment::getStatus, status.trim());
        Page<VisitAppointment> result = appointmentMapper.selectPage(p, qw);
        for (VisitAppointment item : result.getRecords()) {
            enrich(item);
        }
        return result;
    }

    @Override
    @Transactional
    public VisitAppointment review(Long id, String status, String remark, Long adminId) {
        VisitAppointment item = appointmentMapper.selectById(id);
        if (item == null) throw BusinessException.notFound("预约不存在");
        String target = trim(status);
        if (!ADMIN_STATUSES.contains(target)) throw BusinessException.badRequest("无效的审核状态");
        boolean allowed = ("pending".equals(item.getStatus()) && ("approved".equals(target) || "rejected".equals(target)))
                || ("approved".equals(item.getStatus()) && "completed".equals(target));
        if (!allowed) throw BusinessException.badRequest("当前状态不可执行该操作");
        String before = item.getStatus();
        String safeRemark = trim(remark);
        if (safeRemark.length() > 500) safeRemark = safeRemark.substring(0, 500);
        if ("rejected".equals(target) && safeRemark.isEmpty()) {
            throw BusinessException.badRequest("拒绝预约时请填写原因");
        }
        item.setStatus(target);
        item.setAdminRemark(safeRemark);
        item.setReviewedBy(adminId);
        item.setReviewedAt(LocalDateTime.now());
        appointmentMapper.updateById(item);

        String title;
        String content;
        if ("approved".equals(target)) {
            title = "探访预约已通过";
            content = "您预约的 " + item.getVisitDate() + " " + item.getTimeSlot() + " 探访已通过审核，请按时到访。";
        } else if ("rejected".equals(target)) {
            title = "探访预约未通过";
            content = "很抱歉，您预约的 " + item.getVisitDate() + " " + item.getTimeSlot() + " 探访未通过：" + safeRemark;
        } else {
            title = "探访已完成";
            content = "您于 " + item.getVisitDate() + " " + item.getTimeSlot() + " 的探访已登记完成，感谢到访。";
        }
        notificationService.create(item.getUserId(), "VISIT_RESULT", title, content, item.getId());
        auditService.record("REVIEW_VISIT", "VISIT_APPOINTMENT", id,
                Map.of("status", before), Map.of("status", target));
        enrich(item);
        return item;
    }

    private void enrich(VisitAppointment item) {
        if (item.getPetId() != null) {
            PetInfo pet = petInfoMapper.selectById(item.getPetId());
            if (pet != null) {
                item.setPetName(pet.getName());
                List<PetImage> imgs = petImageMapper.selectList(new LambdaQueryWrapper<PetImage>()
                        .eq(PetImage::getPetId, pet.getId())
                        .orderByDesc(PetImage::getIsCover)
                        .orderByAsc(PetImage::getSort)
                        .last("LIMIT 1"));
                if (!imgs.isEmpty()) item.setPetCover(imgs.get(0).getUrl());
            }
        }
        User user = userMapper.selectById(item.getUserId());
        if (user != null) {
            item.setUsername(user.getUsername());
            item.setNickname(user.getNickname());
        }
    }
}
