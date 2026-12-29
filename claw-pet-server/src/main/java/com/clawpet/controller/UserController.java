package com.clawpet.controller;

import com.clawpet.common.Result;
import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.AdoptionStory;
import com.clawpet.entity.FollowupRecord;
import com.clawpet.entity.Notification;
import com.clawpet.entity.User;
import com.clawpet.entity.UserSecurityQuestion;
import com.clawpet.mapper.AdoptApplicationMapper;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.AdoptionStoryMapper;
import com.clawpet.mapper.FollowupRecordMapper;
import com.clawpet.mapper.NotificationMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.mapper.UserSecurityQuestionMapper;
import com.clawpet.service.CommentService;
import com.clawpet.service.FavoriteService;
import com.clawpet.service.AdoptService;
import com.clawpet.service.AuditService;
import com.clawpet.util.PageLimits;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 用户管理控制器 - 管理员操作用户列表查询和删除
 */
@RestController
@RequestMapping("/api")
public class UserController {

    private final UserMapper userMapper;
    private final CommentService commentService;
    private final FavoriteService favoriteService;
    private final AdoptService adoptService;
    private final AdoptApplicationMapper adoptApplicationMapper;
    private final AdoptRecordMapper adoptRecordMapper;
    private final FollowupRecordMapper followupRecordMapper;
    private final AdoptionStoryMapper adoptionStoryMapper;
    private final NotificationMapper notificationMapper;
    private final UserSecurityQuestionMapper userSecurityQuestionMapper;
    private final AuditService auditService;

    public UserController(UserMapper userMapper,
                          CommentService commentService,
                          FavoriteService favoriteService,
                          AdoptService adoptService,
                          AdoptApplicationMapper adoptApplicationMapper,
                          AdoptRecordMapper adoptRecordMapper,
                          FollowupRecordMapper followupRecordMapper,
                          AdoptionStoryMapper adoptionStoryMapper,
                          NotificationMapper notificationMapper,
                          UserSecurityQuestionMapper userSecurityQuestionMapper,
                          AuditService auditService) {
        this.userMapper = userMapper;
        this.commentService = commentService;
        this.favoriteService = favoriteService;
        this.adoptService = adoptService;
        this.adoptApplicationMapper = adoptApplicationMapper;
        this.adoptRecordMapper = adoptRecordMapper;
        this.followupRecordMapper = followupRecordMapper;
        this.adoptionStoryMapper = adoptionStoryMapper;
        this.notificationMapper = notificationMapper;
        this.userSecurityQuestionMapper = userSecurityQuestionMapper;
        this.auditService = auditService;
    }

    /** 分页查询用户列表（仅管理员） */
    @GetMapping("/users/list")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Page<User>> listUsers(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Page<User> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        Page<User> result = userMapper.selectPage(p,
                new LambdaQueryWrapper<User>()
                        .select(User::getId, User::getUsername, User::getNickname,
                                User::getEmail, User::getPhone, User::getAuthStatus,
                                User::getRole, User::getCreatedAt)
                        .orderByDesc(User::getCreatedAt));
        return Result.success(result);
    }

    /** 删除用户（仅管理员）— 级联清理评论、收藏、领养申请 */
    @PostMapping("/users/delete")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    @CacheEvict(value = {"statsHome", "statsDashboard"}, allEntries = true)
    public Result<Void> deleteUser(@RequestBody Map<String, Long> body) {
        Long userId = body.get("userId");
        if (userId == null) return Result.error(400, "用户ID不能为空");
        // 先收集关联业务 ID，再清理所有依赖数据，避免孤儿记录
        List<AdoptApplication> apps = adoptApplicationMapper.selectList(
                new LambdaQueryWrapper<AdoptApplication>().eq(AdoptApplication::getUserId, userId));
        List<AdoptRecord> records = adoptRecordMapper.selectList(
                new LambdaQueryWrapper<AdoptRecord>().eq(AdoptRecord::getUserId, userId));
        List<Long> recordIds = records.stream().map(AdoptRecord::getId).collect(Collectors.toList());
        List<Long> relatedIds = new ArrayList<>(apps.stream().map(AdoptApplication::getId).collect(Collectors.toList()));
        relatedIds.addAll(recordIds);
        if (!recordIds.isEmpty()) {
            followupRecordMapper.delete(new LambdaQueryWrapper<FollowupRecord>()
                    .in(FollowupRecord::getRecordId, recordIds));
        }
        adoptRecordMapper.delete(new LambdaQueryWrapper<AdoptRecord>().eq(AdoptRecord::getUserId, userId));
        adoptionStoryMapper.delete(new LambdaQueryWrapper<AdoptionStory>().eq(AdoptionStory::getUserId, userId));
        userSecurityQuestionMapper.delete(new LambdaQueryWrapper<UserSecurityQuestion>()
                .eq(UserSecurityQuestion::getUserId, userId));
        notificationMapper.delete(new LambdaQueryWrapper<Notification>().eq(Notification::getUserId, userId));
        if (!relatedIds.isEmpty()) {
            notificationMapper.delete(new LambdaQueryWrapper<Notification>()
                    .in(Notification::getRelatedId, relatedIds)
                    .ne(Notification::getType, "COMMENT_REPLY"));
        }
        commentService.deleteByUserId(userId);
        favoriteService.deleteByUserId(userId);
        adoptService.deleteByUserId(userId);
        userMapper.deleteById(userId);
        auditService.record("DELETE_USER", "USER", userId, null, null);
        return Result.success();
    }
}
