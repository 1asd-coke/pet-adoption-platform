package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.common.BusinessException;
import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.AuditLog;
import com.clawpet.entity.Blacklist;
import com.clawpet.entity.FollowupPlan;
import com.clawpet.entity.LoginLog;
import com.clawpet.entity.NotificationOutbox;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.AdoptApplicationMapper;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.AdoptionAgreementMapper;
import com.clawpet.mapper.AuditLogMapper;
import com.clawpet.mapper.BlacklistMapper;
import com.clawpet.mapper.FollowupPlanMapper;
import com.clawpet.mapper.LoginLogMapper;
import com.clawpet.mapper.NotificationOutboxMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.service.AuditService;
import com.clawpet.service.NotificationService;
import com.clawpet.service.TrustAdminService;
import com.clawpet.util.MaskUtil;
import com.clawpet.util.PageLimits;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class TrustAdminServiceImpl implements TrustAdminService {

    private final UserMapper userMapper;
    private final PetInfoMapper petInfoMapper;
    private final AdoptApplicationMapper applicationMapper;
    private final AdoptRecordMapper recordMapper;
    private final AdoptionAgreementMapper agreementMapper;
    private final FollowupPlanMapper planMapper;
    private final BlacklistMapper blacklistMapper;
    private final AuditLogMapper auditLogMapper;
    private final LoginLogMapper loginLogMapper;
    private final NotificationOutboxMapper outboxMapper;
    private final NotificationService notificationService;
    private final AuditService auditService;

    public TrustAdminServiceImpl(UserMapper userMapper, PetInfoMapper petInfoMapper,
                                 AdoptApplicationMapper applicationMapper,
                                 AdoptRecordMapper recordMapper,
                                 AdoptionAgreementMapper agreementMapper,
                                 FollowupPlanMapper planMapper,
                                 BlacklistMapper blacklistMapper,
                                 AuditLogMapper auditLogMapper,
                                 LoginLogMapper loginLogMapper,
                                 NotificationOutboxMapper outboxMapper,
                                 NotificationService notificationService,
                                 AuditService auditService) {
        this.userMapper = userMapper;
        this.petInfoMapper = petInfoMapper;
        this.applicationMapper = applicationMapper;
        this.recordMapper = recordMapper;
        this.agreementMapper = agreementMapper;
        this.planMapper = planMapper;
        this.blacklistMapper = blacklistMapper;
        this.auditLogMapper = auditLogMapper;
        this.loginLogMapper = loginLogMapper;
        this.outboxMapper = outboxMapper;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    private static long count(Long value) {
        return value == null ? 0 : value;
    }

    private static double percent(long numerator, long denominator) {
        if (denominator <= 0) return 0.0;
        return Math.round(numerator * 1000.0 / denominator) / 10.0;
    }

    @Override
    public Map<String, Object> overview() {
        Map<String, Object> data = new LinkedHashMap<>();
        long petTotal = count(petInfoMapper.selectCount(new LambdaQueryWrapper<PetInfo>().eq(PetInfo::getDeleted, 0)));
        long petAvailable = count(petInfoMapper.selectCount(new LambdaQueryWrapper<PetInfo>()
                .eq(PetInfo::getStatus, "available").eq(PetInfo::getDeleted, 0)));
        long petAdopting = count(petInfoMapper.selectCount(new LambdaQueryWrapper<PetInfo>()
                .eq(PetInfo::getStatus, "adopting").eq(PetInfo::getDeleted, 0)));
        long petAdopted = count(petInfoMapper.selectCount(new LambdaQueryWrapper<PetInfo>()
                .eq(PetInfo::getStatus, "adopted").eq(PetInfo::getDeleted, 0)));
        data.put("petTotal", petTotal);
        data.put("petAvailable", petAvailable);
        data.put("petAdopting", petAdopting);
        data.put("petAdopted", petAdopted);
        data.put("adoptionRate", percent(petAdopted, petTotal));

        long appTotal = count(applicationMapper.selectCount(null));
        long appApproved = count(applicationMapper.selectCount(new LambdaQueryWrapper<AdoptApplication>()
                .eq(AdoptApplication::getStatus, "approved")));
        data.put("applicationTotal", appTotal);
        data.put("applicationApproved", appApproved);
        data.put("approvalRate", percent(appApproved, appTotal));

        long agreementSigned = count(agreementMapper.selectCount(null));
        data.put("agreementSigned", agreementSigned);
        data.put("agreementRate", percent(agreementSigned, appApproved));

        long planTotal = count(planMapper.selectCount(null));
        long planDone = count(planMapper.selectCount(new LambdaQueryWrapper<FollowupPlan>()
                .eq(FollowupPlan::getStatus, "done")));
        long planOverdue = count(planMapper.selectCount(new LambdaQueryWrapper<FollowupPlan>()
                .eq(FollowupPlan::getStatus, "overdue")));
        long planPending = count(planMapper.selectCount(new LambdaQueryWrapper<FollowupPlan>()
                .eq(FollowupPlan::getStatus, "pending")));
        data.put("followupTotal", planTotal);
        data.put("followupDone", planDone);
        data.put("followupOverdue", planOverdue);
        data.put("followupPending", planPending);
        data.put("followupCompletionRate", percent(planDone, planTotal));

        LocalDateTime now = LocalDateTime.now();
        long blacklistActive = count(blacklistMapper.selectCount(new LambdaQueryWrapper<Blacklist>()
                .and(w -> w.isNull(Blacklist::getExpiresAt).or().gt(Blacklist::getExpiresAt, now))));
        data.put("blacklistActive", blacklistActive);
        long pendingRealName = count(userMapper.selectCount(new LambdaQueryWrapper<User>()
                .eq(User::getAuthStatus, "pending")));
        data.put("pendingRealName", pendingRealName);

        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        long auditToday = count(auditLogMapper.selectCount(new LambdaQueryWrapper<AuditLog>()
                .ge(AuditLog::getCreatedAt, todayStart)));
        long loginFailuresToday = count(loginLogMapper.selectCount(new LambdaQueryWrapper<LoginLog>()
                .eq(LoginLog::getSuccess, 0).ge(LoginLog::getCreatedAt, todayStart)));
        data.put("auditToday", auditToday);
        data.put("loginFailuresToday", loginFailuresToday);

        long outboxPending = count(outboxMapper.selectCount(new LambdaQueryWrapper<NotificationOutbox>()
                .eq(NotificationOutbox::getStatus, "pending")));
        long outboxFailed = count(outboxMapper.selectCount(new LambdaQueryWrapper<NotificationOutbox>()
                .eq(NotificationOutbox::getStatus, "failed")));
        data.put("outboxPending", outboxPending);
        data.put("outboxFailed", outboxFailed);

        // 平均滞留天数：宠物创建到领养交接的天数
        List<AdoptRecord> records = recordMapper.selectList(null);
        long totalDays = 0;
        int dayCount = 0;
        if (records != null) {
            for (AdoptRecord record : records) {
                if (record.getAdoptTime() == null || record.getPetId() == null) continue;
                PetInfo pet = petInfoMapper.selectById(record.getPetId());
                if (pet == null || pet.getCreatedAt() == null) continue;
                long days = ChronoUnit.DAYS.between(pet.getCreatedAt(), record.getAdoptTime());
                if (days >= 0) {
                    totalDays += days;
                    dayCount++;
                }
            }
        }
        data.put("avgStayDays", dayCount == 0 ? 0.0 : Math.round(totalDays * 10.0 / dayCount) / 10.0);
        return data;
    }

    @Override
    public Page<Map<String, Object>> listRealNameRequests(int page, int size, String status) {
        Page<User> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        LambdaQueryWrapper<User> qw = new LambdaQueryWrapper<User>()
                .select(User::getId, User::getUsername, User::getNickname, User::getPhone,
                        User::getRealName, User::getIdCard, User::getAuthStatus,
                        User::getCreatedAt, User::getUpdatedAt);
        if (StringUtils.hasText(status)) {
            qw.eq(User::getAuthStatus, status);
        } else {
            qw.in(User::getAuthStatus, "pending", "verified", "rejected");
        }
        qw.orderByDesc(User::getUpdatedAt).orderByDesc(User::getId);
        Page<User> users = userMapper.selectPage(p, qw);
        Page<Map<String, Object>> result = new Page<>(users.getCurrent(), users.getSize(), users.getTotal());
        List<Map<String, Object>> records = new ArrayList<>();
        if (users.getRecords() != null) {
            for (User u : users.getRecords()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", u.getId());
                item.put("username", u.getUsername());
                item.put("nickname", u.getNickname());
                item.put("phone", MaskUtil.maskPhone(u.getPhone()));
                item.put("realName", MaskUtil.maskName(u.getRealName()));
                item.put("idCard", MaskUtil.maskIdCard(u.getIdCard()));
                item.put("authStatus", u.getAuthStatus());
                item.put("createdAt", u.getCreatedAt());
                item.put("updatedAt", u.getUpdatedAt());
                records.add(item);
            }
        }
        result.setRecords(records);
        return result;
    }

    @Override
    public Map<String, Object> getRealNameDetail(Long userId, Long adminId) {
        User user = userMapper.selectById(userId);
        if (user == null) throw BusinessException.notFound("用户不存在");
        auditService.recordAs(adminId, "admin", "VIEW_PII", "USER", userId, null,
                Map.of("fields", "realName,idCard,phone,address"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", user.getId());
        data.put("username", user.getUsername());
        data.put("nickname", user.getNickname());
        data.put("phone", user.getPhone());
        data.put("realName", user.getRealName());
        data.put("idCard", user.getIdCard());
        data.put("address", user.getAddress());
        data.put("authStatus", user.getAuthStatus());
        data.put("createdAt", user.getCreatedAt());
        return data;
    }

    @Override
    @Transactional
    public User reviewRealName(Long userId, String status, String remark, Long adminId) {
        if (!"verified".equals(status) && !"rejected".equals(status)) {
            throw BusinessException.badRequest("审核结果只能是通过或拒绝");
        }
        User user = userMapper.selectById(userId);
        if (user == null) throw BusinessException.notFound("用户不存在");
        if (!"pending".equals(user.getAuthStatus())) {
            throw BusinessException.conflict("该用户当前没有待审核的实名认证申请");
        }
        String beforeStatus = user.getAuthStatus();
        user.setAuthStatus(status);
        userMapper.updateById(user);
        String content = "verified".equals(status)
                ? "您的实名认证已通过审核"
                : "您的实名认证未通过审核" + (StringUtils.hasText(remark) ? "，原因：" + remark.trim() : "");
        notificationService.create(userId, "VERIFY_RESULT", "实名认证审核结果", content, null);
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("authStatus", beforeStatus);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("authStatus", status);
        after.put("remark", remark == null ? "" : remark.trim());
        auditService.recordAs(adminId, "admin", "REVIEW_REAL_NAME", "USER", userId, before, after);
        user.setPassword(null);
        return user;
    }
}
