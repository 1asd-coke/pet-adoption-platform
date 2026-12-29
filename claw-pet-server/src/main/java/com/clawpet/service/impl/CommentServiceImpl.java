package com.clawpet.service.impl;

import com.clawpet.common.BusinessException;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.PetComment;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.PetCommentMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.service.CommentService;
import com.clawpet.service.NotificationService;
import com.clawpet.util.PageLimits;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 评论服务实现 - 评论/回复的增删改查、级联通知
 */
@Service
public class CommentServiceImpl implements CommentService {

    private static final int MAX_CONTENT_LENGTH = 1000;
    private static final int MAX_DELETE_SUBTREE_SIZE = 2000;

    private final PetCommentMapper commentMapper;
    private final UserMapper userMapper;
    private final PetInfoMapper petInfoMapper;
    private final NotificationService notificationService;

    public CommentServiceImpl(PetCommentMapper commentMapper, UserMapper userMapper,
                              PetInfoMapper petInfoMapper,
                              NotificationService notificationService) {
        this.commentMapper = commentMapper;
        this.userMapper = userMapper;
        this.petInfoMapper = petInfoMapper;
        this.notificationService = notificationService;
    }

    /**
     * 批量填充评论的用户昵称、头像和回复目标用户名称（一次查询用户，避免 N+1）
     */
    private void enrichComments(List<PetComment> comments) {
        if (comments == null || comments.isEmpty()) return;
        Set<Long> userIds = new HashSet<>();
        for (PetComment c : comments) {
            if (c.getUserId() != null) userIds.add(c.getUserId());
            if (c.getReplyToUserId() != null) userIds.add(c.getReplyToUserId());
        }
        Map<Long, User> users = Map.of();
        if (!userIds.isEmpty()) {
            List<User> list = userMapper.selectBatchIds(userIds);
            if (list != null) {
                users = list.stream().collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
            }
        }
        for (PetComment c : comments) {
            User user = users.get(c.getUserId());
            if (user != null) {
                c.setUserName(displayName(user));
                c.setUserAvatar(user.getAvatar());
            }
            User replyUser = users.get(c.getReplyToUserId());
            if (replyUser != null) {
                c.setReplyToUserName(displayName(replyUser));
            }
        }
    }

    private void enrichComment(PetComment comment) {
        if (comment != null) enrichComments(List.of(comment));
    }

    private static String displayName(User user) {
        return user.getNickname() != null && !user.getNickname().isEmpty()
                ? user.getNickname() : user.getUsername();
    }

    /**
     * 分页查询某宠物的评论：先按顶级评论数据库分页，再一次性挂载本页顶级评论的回复
     */
    @Override
    public Page<PetComment> listByPet(int page, int size, Long petId) {
        int safePage = PageLimits.page(page);
        int safeSize = PageLimits.size(size);

        Page<PetComment> result = commentMapper.selectPage(
                new Page<>(safePage, safeSize),
                new LambdaQueryWrapper<PetComment>()
                        .eq(PetComment::getPetId, petId)
                        .eq(PetComment::getStatus, "active")
                        .and(w -> w.isNull(PetComment::getParentId).or().eq(PetComment::getParentId, 0L))
                        .orderByAsc(PetComment::getCreatedAt));

        List<PetComment> topLevel = result == null ? new ArrayList<>() : result.getRecords();
        if (topLevel == null || topLevel.isEmpty()) {
            if (result == null) {
                result = new Page<>(safePage, safeSize, 0);
            }
            result.setRecords(new ArrayList<>());
            return result;
        }

        List<Long> topIds = topLevel.stream().map(PetComment::getId).collect(Collectors.toList());
        List<PetComment> replies = commentMapper.selectList(
                new LambdaQueryWrapper<PetComment>()
                        .in(PetComment::getParentId, topIds)
                        .eq(PetComment::getStatus, "active")
                        .orderByAsc(PetComment::getCreatedAt));
        if (replies == null) replies = new ArrayList<>();
        Map<Long, List<PetComment>> grouped = replies.stream()
                .collect(Collectors.groupingBy(PetComment::getParentId));

        enrichComments(topLevel);
        enrichComments(replies);
        for (PetComment top : topLevel) {
            top.setReplies(grouped.getOrDefault(top.getId(), new ArrayList<>()));
        }
        return result;
    }

    /**
     * 分页查询某用户发表的评论
     */
    @Override
    public Page<PetComment> listByUser(int page, int size, Long userId) {
        Page<PetComment> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        LambdaQueryWrapper<PetComment> qw = new LambdaQueryWrapper<PetComment>()
                .eq(PetComment::getUserId, userId)
                .eq(PetComment::getStatus, "active")
                .orderByDesc(PetComment::getCreatedAt);
        Page<PetComment> result = commentMapper.selectPage(p, qw);

        List<PetComment> records = result.getRecords();
        enrichComments(records);
        for (PetComment c : records) {
            // 填充宠物名称
            if (c.getPetId() != null) {
                PetInfo pet = petInfoMapper.selectById(c.getPetId());
                if (pet != null) c.setPetName(pet.getName());
            }
        }
        return result;
    }

    /**
     * 分页查询回复某用户的评论（别人回复我的）
     */
    @Override
    public Page<PetComment> listRepliedToUser(int page, int size, Long userId) {
        Page<PetComment> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        // 查询 replyToUserId = userId 的评论（别人回复该用户的）
        LambdaQueryWrapper<PetComment> qw = new LambdaQueryWrapper<PetComment>()
                .eq(PetComment::getReplyToUserId, userId)
                .eq(PetComment::getStatus, "active")
                .orderByDesc(PetComment::getCreatedAt);
        Page<PetComment> result = commentMapper.selectPage(p, qw);

        List<PetComment> records = result.getRecords();
        enrichComments(records);
        for (PetComment c : records) {
            if (c.getPetId() != null) {
                PetInfo pet = petInfoMapper.selectById(c.getPetId());
                if (pet != null) c.setPetName(pet.getName());
            }
        }
        return result;
    }

    /**
     * 新增评论或回复，如果是回复则通知被回复人。
     * 校验：宠物存在、内容非空且不超长、父评论属于同一宠物且有效、回复对象必须是该评论线程参与者。
     */
    @Override
    @Transactional
    public Long add(PetComment comment) {
        if (comment == null) {
            throw new IllegalArgumentException("评论内容不能为空");
        }
        String content = comment.getContent();
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("评论内容不能为空");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new IllegalArgumentException("评论内容不能超过 " + MAX_CONTENT_LENGTH + " 字");
        }
        if (comment.getPetId() == null || petInfoMapper.selectById(comment.getPetId()) == null) {
            throw BusinessException.notFound("宠物不存在");
        }

        comment.setStatus("active");
        if (comment.getParentId() == null) {
            comment.setParentId(0L);
        }

        Long replyToUserId = null;
        if (comment.getParentId() > 0) {
            PetComment parent = commentMapper.selectById(comment.getParentId());
            if (parent == null || !"active".equals(parent.getStatus())
                    || !comment.getPetId().equals(parent.getPetId())) {
                throw BusinessException.badRequest("父评论不存在或不属于该宠物");
            }
            // 所有回复统一挂到顶级评论线程下，避免回复的回复形成多层孤儿
            Long threadRootId = parent.getParentId() != null && parent.getParentId() > 0
                    ? parent.getParentId() : parent.getId();
            comment.setParentId(threadRootId);

            Long targetId = comment.getReplyToUserId();
            if (targetId == null) {
                targetId = parent.getUserId();
            } else {
                boolean valid = targetId.equals(parent.getUserId()) || targetId.equals(comment.getUserId());
                if (!valid && commentMapper.selectCount(new LambdaQueryWrapper<PetComment>()
                        .eq(PetComment::getParentId, threadRootId)
                        .eq(PetComment::getUserId, targetId)
                        .eq(PetComment::getStatus, "active")) > 0) {
                    valid = true;
                }
                if (!valid) {
                    throw BusinessException.badRequest("回复对象不合法");
                }
            }
            if (targetId == null || userMapper.selectById(targetId) == null) {
                throw BusinessException.badRequest("回复对象不存在");
            }
            comment.setReplyToUserId(targetId);
            replyToUserId = targetId;
        } else {
            comment.setReplyToUserId(null);
        }

        commentMapper.insert(comment);

        // 如果是回复评论，通知被回复人（不通知自己）
        if (replyToUserId != null && !replyToUserId.equals(comment.getUserId())) {
            User replier = userMapper.selectById(comment.getUserId());
            String replierName = replier != null ? displayName(replier) : "某用户";
            notificationService.create(replyToUserId, "COMMENT_REPLY",
                    replierName + " 回复了你的评论",
                    comment.getContent(), comment.getId());
        }

        return comment.getId();
    }

    /**
     * 更新评论内容：只能改自己的评论（管理员除外），且只允许改 content
     */
    @Override
    @Transactional
    public void update(Long id, PetComment comment, Long userId, boolean isAdmin) {
        PetComment existing = commentMapper.selectById(id);
        if (existing == null) {
            throw BusinessException.notFound("评论不存在");
        }
        if (!isAdmin && !existing.getUserId().equals(userId)) {
            throw new AccessDeniedException("无权修改他人评论");
        }
        if (comment.getContent() == null || comment.getContent().isBlank()) {
            throw new IllegalArgumentException("评论内容不能为空");
        }
        if (comment.getContent().length() > MAX_CONTENT_LENGTH) {
            throw new IllegalArgumentException("评论内容不能超过 " + MAX_CONTENT_LENGTH + " 字");
        }
        existing.setContent(comment.getContent());
        commentMapper.updateById(existing);
    }

    /**
     * 删除某用户的所有评论（级联删除用户时使用）
     */
    @Override
    public void deleteByUserId(Long userId) {
        commentMapper.delete(new LambdaQueryWrapper<PetComment>()
                .eq(PetComment::getUserId, userId));
    }

    /**
     * 删除评论（BFS 收集整棵回复子树并级联删除关联通知）：只能删自己的评论（管理员除外）
     */
    @Override
    @Transactional
    public void delete(Long id, Long userId, boolean isAdmin) {
        PetComment existing = commentMapper.selectById(id);
        if (existing == null) {
            throw BusinessException.notFound("评论不存在");
        }
        if (!isAdmin && !existing.getUserId().equals(userId)) {
            throw new AccessDeniedException("无权删除他人评论");
        }

        // 广度优先收集自身及所有后代回复，避免深层回复成为孤儿
        List<Long> idsToDelete = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(id);
        visited.add(id);
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            idsToDelete.add(current);
            if (idsToDelete.size() > MAX_DELETE_SUBTREE_SIZE) {
                throw BusinessException.badRequest("评论回复层级异常，无法删除");
            }
            List<PetComment> children = commentMapper.selectList(
                    new LambdaQueryWrapper<PetComment>()
                            .eq(PetComment::getParentId, current));
            if (children == null) continue;
            for (PetComment child : children) {
                if (child.getId() != null && visited.add(child.getId())) {
                    queue.add(child.getId());
                }
            }
        }

        // 删除评论及其回复
        commentMapper.deleteByIds(idsToDelete);

        // 级联删除关联的通知
        notificationService.deleteByRelatedIds(idsToDelete);
    }
}
