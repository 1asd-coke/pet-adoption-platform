package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.common.BusinessException;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.FollowupPlan;
import com.clawpet.entity.FollowupRecord;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.FollowupPlanMapper;
import com.clawpet.mapper.FollowupRecordMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.service.AuditService;
import com.clawpet.service.FollowupPlanService;
import com.clawpet.service.NotificationService;
import com.clawpet.service.OutboxService;
import com.clawpet.util.PageLimits;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class FollowupPlanServiceImpl implements FollowupPlanService {

    private final FollowupPlanMapper planMapper;
    private final AdoptRecordMapper adoptRecordMapper;
    private final FollowupRecordMapper followupRecordMapper;
    private final PetInfoMapper petInfoMapper;
    private final UserMapper userMapper;
    private final NotificationService notificationService;
    private final OutboxService outboxService;
    private final AuditService auditService;

    public FollowupPlanServiceImpl(FollowupPlanMapper planMapper,
                                   AdoptRecordMapper adoptRecordMapper,
                                   FollowupRecordMapper followupRecordMapper,
                                   PetInfoMapper petInfoMapper,
                                   UserMapper userMapper,
                                   NotificationService notificationService,
                                   OutboxService outboxService,
                                   AuditService auditService) {
        this.planMapper = planMapper;
        this.adoptRecordMapper = adoptRecordMapper;
        this.followupRecordMapper = followupRecordMapper;
        this.petInfoMapper = petInfoMapper;
        this.userMapper = userMapper;
        this.notificationService = notificationService;
        this.outboxService = outboxService;
        this.auditService = auditService;
    }

    private void enrich(FollowupPlan plan, boolean withUser) {
        if (plan == null) return;
        if (plan.getPetId() != null) {
            PetInfo pet = petInfoMapper.selectById(plan.getPetId());
            if (pet != null) plan.setPetName(pet.getName());
        }
        if (withUser && plan.getUserId() != null) {
            User user = userMapper.selectById(plan.getUserId());
            if (user != null) {
                plan.setUserName(StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername());
                plan.setPhone(user.getPhone());
            }
        }
    }

    @Override
    public List<FollowupPlan> listByUser(Long userId) {
        List<FollowupPlan> list = planMapper.selectList(new LambdaQueryWrapper<FollowupPlan>()
                .eq(FollowupPlan::getUserId, userId)
                .orderByAsc(FollowupPlan::getDueDate)
                .orderByAsc(FollowupPlan::getId));
        list.forEach(p -> enrich(p, false));
        return list;
    }

    @Override
    public Page<FollowupPlan> listAdmin(int page, int size, String status) {
        Page<FollowupPlan> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        Page<FollowupPlan> result = planMapper.selectPage(p, new LambdaQueryWrapper<FollowupPlan>()
                .eq(StringUtils.hasText(status), FollowupPlan::getStatus, status)
                .orderByAsc(FollowupPlan::getDueDate)
                .orderByAsc(FollowupPlan::getId));
        result.getRecords().forEach(plan -> enrich(plan, true));
        return result;
    }

    @Override
    @Transactional
    public FollowupPlan complete(Long planId, String content, String images, Long operatorId) {
        if (!StringUtils.hasText(content)) throw BusinessException.badRequest("回访内容不能为空");
        FollowupPlan plan = planMapper.selectById(planId);
        if (plan == null) throw BusinessException.notFound("回访计划不存在");
        if ("done".equals(plan.getStatus())) throw BusinessException.conflict("该回访计划已完成");
        AdoptRecord record = adoptRecordMapper.selectById(plan.getRecordId());
        if (record == null) throw BusinessException.notFound("领养记录不存在");

        FollowupRecord followup = new FollowupRecord();
        followup.setRecordId(plan.getRecordId());
        followup.setContent(content.trim());
        followup.setImages(images == null ? "" : images);
        followup.setFollowupTime(LocalDateTime.now());
        followupRecordMapper.insert(followup);

        String beforeStatus = plan.getStatus();
        plan.setStatus("done");
        plan.setCompletedAt(LocalDateTime.now());
        plan.setNote(content.trim().length() > 500 ? content.trim().substring(0, 500) : content.trim());
        planMapper.updateById(plan);

        Long remaining = planMapper.selectCount(new LambdaQueryWrapper<FollowupPlan>()
                .eq(FollowupPlan::getRecordId, plan.getRecordId())
                .ne(FollowupPlan::getStatus, "done"));
        record.setFollowupStatus(remaining == null || remaining == 0 ? "done" : "pending");
        adoptRecordMapper.updateById(record);

        notificationService.create(plan.getUserId(), "FOLLOWUP_DONE", "回访已完成",
                "工作人员已完成本次回访记录，感谢您的配合", plan.getRecordId());
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", beforeStatus);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", "done");
        after.put("planId", plan.getId());
        auditService.recordAs(operatorId, "admin", "COMPLETE_FOLLOWUP", "FOLLOWUP_PLAN",
                plan.getId(), before, after);
        return plan;
    }

    @Override
    @Transactional
    public int markOverdueAndRemind() {
        LocalDate today = LocalDate.now();
        List<FollowupPlan> overdue = planMapper.selectList(new LambdaQueryWrapper<FollowupPlan>()
                .eq(FollowupPlan::getStatus, "pending")
                .lt(FollowupPlan::getDueDate, today));
        for (FollowupPlan plan : overdue) {
            plan.setStatus("overdue");
            planMapper.updateById(plan);
        }
        List<FollowupPlan> due = planMapper.selectList(new LambdaQueryWrapper<FollowupPlan>()
                .in(FollowupPlan::getStatus, "pending", "overdue")
                .le(FollowupPlan::getDueDate, today)
                .eq(FollowupPlan::getReminderSent, 0));
        int reminded = 0;
        for (FollowupPlan plan : due) {
            plan.setReminderSent(1);
            planMapper.updateById(plan);
            String petName = "";
            if (plan.getPetId() != null) {
                PetInfo pet = petInfoMapper.selectById(plan.getPetId());
                if (pet != null) petName = pet.getName();
            }
            String title = "回访提醒";
            String content = "您领养的宠物" + (petName.isBlank() ? "" : "「" + petName + "」")
                    + "应于 " + plan.getDueDate() + " 完成回访，请配合工作人员完成回访";
            notificationService.create(plan.getUserId(), "FOLLOWUP_REMIND", title, content, plan.getRecordId());
            User user = userMapper.selectById(plan.getUserId());
            if (user != null && StringUtils.hasText(user.getPhone())) {
                outboxService.enqueue("sms", user.getPhone(), title, content, null);
            }
            reminded++;
        }
        return reminded;
    }
}
