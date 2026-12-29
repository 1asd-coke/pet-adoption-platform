package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.common.BusinessException;
import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.AdoptApplicationMapper;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.service.AdoptEventService;
import com.clawpet.service.AdoptService;
import com.clawpet.service.BlacklistService;
import com.clawpet.service.NotificationService;
import com.clawpet.util.PageLimits;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 领养服务实现 - 申请提交、审核、取消、超时释放，含状态机条件更新、事件日志与通知。
 */
@Service
public class AdoptServiceImpl implements AdoptService {

    private static final String STATUS_PENDING = "pending";
    private static final String STATUS_APPROVED = "approved";
    private static final String STATUS_REJECTED = "rejected";
    private static final String STATUS_CANCELLED = "cancelled";
    private static final String STATUS_EXPIRED = "expired";

    private static String statusLabel(String status) {
        if (status == null) return "未知";
        return switch (status) {
            case STATUS_PENDING -> "待审核";
            case STATUS_APPROVED -> "已通过";
            case STATUS_REJECTED -> "已拒绝";
            case STATUS_CANCELLED -> "已取消";
            case STATUS_EXPIRED -> "已过期";
            default -> status;
        };
    }

    private final AdoptApplicationMapper applicationMapper;
    private final AdoptRecordMapper adoptRecordMapper;
    private final PetInfoMapper petInfoMapper;
    private final UserMapper userMapper;
    private final NotificationService notificationService;
    private final AdoptEventService eventService;
    private final BlacklistService blacklistService;

    public AdoptServiceImpl(AdoptApplicationMapper applicationMapper,
                            AdoptRecordMapper adoptRecordMapper,
                            PetInfoMapper petInfoMapper,
                            UserMapper userMapper,
                            NotificationService notificationService,
                            AdoptEventService eventService,
                            BlacklistService blacklistService) {
        this.applicationMapper = applicationMapper;
        this.adoptRecordMapper = adoptRecordMapper;
        this.petInfoMapper = petInfoMapper;
        this.userMapper = userMapper;
        this.notificationService = notificationService;
        this.eventService = eventService;
        this.blacklistService = blacklistService;
    }

    /**
     * 填充申请的宠物名称、品种和申请人的用户信息
     */
    private void enrichApplication(AdoptApplication app) {
        if (app == null) return;
        if (app.getPetId() != null) {
            PetInfo pet = petInfoMapper.selectById(app.getPetId());
            if (pet != null) {
                app.setPetName(pet.getName());
                app.setPetBreed(pet.getBreed());
            }
        }
        User user = null;
        if (app.getUserId() != null) {
            user = userMapper.selectById(app.getUserId());
            if (user != null) {
                app.setUserName(user.getNickname() != null && !user.getNickname().isEmpty()
                        ? user.getNickname() : user.getUsername());
                app.setUserAvatar(user.getAvatar());
                app.setRealName(user.getRealName());
            }
        }
        // 优先展示申请提交时的联系方式快照，缺失才回退到当前用户资料
        if (StringUtils.hasText(app.getContactPhone())) {
            app.setPhone(app.getContactPhone());
        } else if (user != null) {
            app.setPhone(user.getPhone());
        }
        String snapshotAddress = StringUtils.hasText(app.getContactAddress())
                ? app.getContactAddress() : app.getAddress();
        if (StringUtils.hasText(snapshotAddress)) {
            app.setAddress(snapshotAddress);
        } else if (user != null && StringUtils.hasText(user.getAddress())) {
            app.setAddress(user.getAddress());
        }
    }

    /**
     * 提交领养申请：只允许 available；用条件更新抢占宠物，避免并发重复申请。
     */
    @Override
    @Transactional
    @CacheEvict(value = {"statsHome", "statsDashboard"}, allEntries = true)
    public void apply(AdoptApplication app) {
        if (app == null || app.getPetId() == null) {
            throw BusinessException.badRequest("宠物ID不能为空");
        }
        PetInfo pet = petInfoMapper.selectById(app.getPetId());
        if (pet == null) throw BusinessException.notFound("宠物不存在");
        if ("adopted".equals(pet.getStatus())) throw BusinessException.conflict("该宠物已被领养");
        if ("adopting".equals(pet.getStatus())) throw BusinessException.conflict("该宠物正在办理领养中");
        if (!"available".equals(pet.getStatus())) throw BusinessException.conflict("该宠物当前不可申请领养");
        if (app.getUserId() != null && blacklistService.isBlacklisted(app.getUserId())) {
            throw BusinessException.forbidden("您已被列入领养黑名单，暂时无法提交领养申请");
        }

        // 表单提交字段 phone/address 映射到持久化列 contact_phone/contact_address，保存申请时快照
        if (!StringUtils.hasText(app.getContactPhone()) && StringUtils.hasText(app.getPhone())) {
            app.setContactPhone(app.getPhone());
        }
        if (!StringUtils.hasText(app.getContactAddress()) && StringUtils.hasText(app.getAddress())) {
            app.setContactAddress(app.getAddress());
        }

        // 条件更新：只有一个请求能把 available 改成 adopting
        int updated = petInfoMapper.updateStatusIfCurrent(pet.getId(), "available", "adopting");
        if (updated == 0) {
            throw BusinessException.conflict("该宠物已被其他申请占用，请刷新后重试");
        }

        app.setStatus(STATUS_PENDING);
        applicationMapper.insert(app);
        eventService.record(app.getId(), app.getPetId(), app.getUserId(), "APPLIED",
                "available", "adopting", app.getUserId(), "提交领养申请");

        // 通知所有管理员有新申请
        String petName = pet.getName() != null ? pet.getName() : "未知";
        List<User> admins = userMapper.selectList(
                new LambdaQueryWrapper<User>().eq(User::getRole, "admin")
        );
        for (User admin : admins) {
            notificationService.create(admin.getId(), "NEW_APPLICATION",
                    "新领养申请",
                    "用户提交了 " + petName + " 的领养申请",
                    app.getId());
        }
    }

    @Override
    public Page<AdoptApplication> listByUser(int page, int size, Long userId) {
        Page<AdoptApplication> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        Page<AdoptApplication> result = applicationMapper.selectPage(p,
                new LambdaQueryWrapper<AdoptApplication>()
                        .eq(AdoptApplication::getUserId, userId)
                        .orderByDesc(AdoptApplication::getCreatedAt));
        result.getRecords().forEach(this::enrichApplication);
        return result;
    }

    @Override
    public Page<AdoptApplication> listAll(int page, int size, String status) {
        Page<AdoptApplication> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        Page<AdoptApplication> result = applicationMapper.selectPage(p,
                new LambdaQueryWrapper<AdoptApplication>()
                        .eq(StringUtils.hasText(status), AdoptApplication::getStatus, status)
                        .orderByDesc(AdoptApplication::getCreatedAt));
        result.getRecords().forEach(this::enrichApplication);
        return result;
    }

    @Override
    public AdoptApplication getById(Long id) {
        AdoptApplication app = applicationMapper.selectById(id);
        if (app == null) {
            throw BusinessException.notFound("申请不存在");
        }
        enrichApplication(app);
        return app;
    }

    /**
     * 审核申请：用 pending 条件更新抢占审核权（替代 synchronized），
     * 通过则创建领养记录并把宠物 adopting→adopted；拒绝则 restoring adopting→available。
     */
    @Override
    @Transactional
    @CacheEvict(value = {"statsHome", "statsDashboard"}, allEntries = true)
    public void review(Long id, String status, String rejectReason, Long reviewUserId) {
        if (!STATUS_APPROVED.equals(status) && !STATUS_REJECTED.equals(status)) {
            throw BusinessException.badRequest("审核结果只能是通过或拒绝");
        }
        if (STATUS_REJECTED.equals(status) && !StringUtils.hasText(rejectReason)) {
            throw BusinessException.badRequest("拒绝时必须填写拒绝原因");
        }
        AdoptApplication app = applicationMapper.selectById(id);
        if (app == null) {
            throw BusinessException.notFound("申请不存在");
        }
        if (!STATUS_PENDING.equals(app.getStatus())) {
            throw BusinessException.conflict("该申请已处理（当前状态：" + statusLabel(app.getStatus()) + "），不可重复操作");
        }

        LocalDateTime now = LocalDateTime.now();
        String reason = STATUS_REJECTED.equals(status) ? rejectReason : null;
        int updated = applicationMapper.reviewIfPending(id, status, reviewUserId, now, reason);
        if (updated == 0) {
            throw BusinessException.conflict("该申请已被其他管理员处理，请刷新后重试");
        }

        PetInfo pet = petInfoMapper.selectById(app.getPetId());
        if (STATUS_APPROVED.equals(status)) {
            // 审核通过只表示获得领养资格，宠物保持 adopting（预占）；
            // 待领养人在线签署领养协议后由 AgreementService 完成交接（adopted + 记录 + 7/30/90 回访计划）。
            if (pet == null || !"adopting".equals(pet.getStatus())) {
                throw BusinessException.conflict("宠物当前状态不是领养中，无法通过审核");
            }
        } else {
            int petUpdated = petInfoMapper.updateStatusIfCurrent(app.getPetId(), "adopting", "available");
            if (petUpdated == 0) {
                throw BusinessException.conflict("宠物当前状态异常，无法拒绝该申请");
            }
        }

        eventService.record(app.getId(), app.getPetId(), app.getUserId(),
                STATUS_APPROVED.equals(status) ? "APPROVED" : "REJECTED",
                STATUS_PENDING, status, reviewUserId,
                STATUS_REJECTED.equals(status) ? rejectReason : "审核通过");

        String petName = pet != null ? pet.getName() : "未知";
        String resultLabel = STATUS_APPROVED.equals(status) ? "已通过" : "未通过";
        String content = STATUS_APPROVED.equals(status)
                ? "宠物: " + petName + "，申请已通过，请在「我的申请」中签署领养协议完成领养交接"
                : "宠物: " + petName + "，申请状态: 未通过";
        notificationService.create(app.getUserId(), "ADOPT_RESULT",
                "领养申请" + resultLabel, content, app.getId());
    }

    /**
     * 删除申请记录：待审核申请删除时释放宠物；已通过申请禁止直接删除。
     */
    @Override
    @Transactional
    @CacheEvict(value = {"statsHome", "statsDashboard"}, allEntries = true)
    public void delete(Long id) {
        AdoptApplication app = applicationMapper.selectById(id);
        if (app == null) {
            throw BusinessException.notFound("申请不存在");
        }
        if (STATUS_APPROVED.equals(app.getStatus())) {
            throw BusinessException.conflict("已通过的申请不能直接删除，请走退回流程");
        }
        if (STATUS_PENDING.equals(app.getStatus())) {
            petInfoMapper.updateStatusIfCurrent(app.getPetId(), "adopting", "available");
        }
        applicationMapper.deleteById(id);
        eventService.record(app.getId(), app.getPetId(), app.getUserId(), "DELETED",
                app.getStatus(), null, null, "删除申请记录");
    }

    /**
     * 用户取消自己的待审核申请：独立 cancelled 状态，条件更新避免与审核竞争。
     */
    @Override
    @Transactional
    @CacheEvict(value = {"statsHome", "statsDashboard"}, allEntries = true)
    public void cancel(Long id, Long userId) {
        AdoptApplication app = applicationMapper.selectById(id);
        if (app == null) {
            throw BusinessException.notFound("申请不存在");
        }
        if (!app.getUserId().equals(userId)) {
            throw BusinessException.forbidden("只能取消自己的申请");
        }
        if (!STATUS_PENDING.equals(app.getStatus())) {
            throw BusinessException.conflict("只能取消待审核的申请");
        }

        int updated = applicationMapper.cancelIfPending(id);
        if (updated == 0) {
            throw BusinessException.conflict("该申请已被处理，无法取消");
        }
        int petUpdated = petInfoMapper.updateStatusIfCurrent(app.getPetId(), "adopting", "available");
        if (petUpdated == 0) {
            throw BusinessException.conflict("宠物当前状态异常，取消失败");
        }
        eventService.record(app.getId(), app.getPetId(), app.getUserId(), "CANCELLED",
                STATUS_PENDING, STATUS_CANCELLED, userId, "用户取消申请");
    }

    /**
     * 超时释放：pending 超过指定天数自动置为 expired，并释放宠物为 available。
     */
    @Override
    @Transactional
    @CacheEvict(value = {"statsHome", "statsDashboard"}, allEntries = true)
    public int expirePending(int timeoutDays) {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(Math.max(timeoutDays, 1));
        List<AdoptApplication> candidates = applicationMapper.selectList(
                new LambdaQueryWrapper<AdoptApplication>()
                        .eq(AdoptApplication::getStatus, STATUS_PENDING)
                        .lt(AdoptApplication::getCreatedAt, cutoff));
        int count = 0;
        for (AdoptApplication app : candidates) {
            int updated = applicationMapper.expireIfPending(app.getId());
            if (updated == 0) continue;
            petInfoMapper.updateStatusIfCurrent(app.getPetId(), "adopting", "available");
            eventService.record(app.getId(), app.getPetId(), app.getUserId(), "EXPIRED",
                    STATUS_PENDING, STATUS_EXPIRED, 0L, "超时未审核，系统自动过期");
            notificationService.create(app.getUserId(), "ADOPT_RESULT",
                    "领养申请已过期",
                    "申请超时未审核已自动过期，宠物已重新开放领养",
                    app.getId());
            count++;
        }
        return count;
    }

    /**
     * 删除某用户的所有领养申请（级联删除用户时使用）；待审核申请先释放宠物。
     */
    @Override
    @Transactional
    @CacheEvict(value = {"statsHome", "statsDashboard"}, allEntries = true)
    public void deleteByUserId(Long userId) {
        List<AdoptApplication> apps = applicationMapper.selectList(
                new LambdaQueryWrapper<AdoptApplication>().eq(AdoptApplication::getUserId, userId));
        for (AdoptApplication app : apps) {
            if (STATUS_PENDING.equals(app.getStatus())) {
                petInfoMapper.updateStatusIfCurrent(app.getPetId(), "adopting", "available");
            }
        }
        applicationMapper.delete(new LambdaQueryWrapper<AdoptApplication>()
                .eq(AdoptApplication::getUserId, userId));
    }
}
