package com.clawpet.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.common.BusinessException;
import com.clawpet.entity.PetComment;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.PetCommentMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CommentServiceImplTest {

    @Mock
    private PetCommentMapper commentMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private PetInfoMapper petInfoMapper;
    @Mock
    private NotificationService notificationService;

    private CommentServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CommentServiceImpl(commentMapper, userMapper, petInfoMapper, notificationService);
    }

    private static PetComment comment(long id, long parentId, long userId, Long replyToUserId) {
        PetComment c = new PetComment();
        c.setId(id);
        c.setPetId(1L);
        c.setParentId(parentId);
        c.setUserId(userId);
        c.setReplyToUserId(replyToUserId);
        c.setContent("内容" + id);
        c.setStatus("active");
        return c;
    }

    private static User user(long id, String username, String nickname) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setNickname(nickname);
        u.setAvatar("/profile/avatar/" + id + ".jpg");
        return u;
    }

    private static PetInfo pet() {
        PetInfo p = new PetInfo();
        p.setId(1L);
        p.setName("奶糖");
        return p;
    }

    @Test
    void 宠物评论按顶级评论分页并挂载回复且填充用户信息() {
        PetComment top = comment(1L, 0L, 10L, null);
        PetComment reply = comment(2L, 1L, 11L, 10L);
        Page<PetComment> topPage = new Page<>(1, 10, 1);
        topPage.setRecords(List.of(top));
        when(commentMapper.selectPage(any(), any())).thenReturn(topPage);
        when(commentMapper.selectList(any())).thenReturn(List.of(reply));
        when(userMapper.selectBatchIds(any())).thenReturn(List.of(
                user(10L, "user10", null), user(11L, "user11", "昵称11")));

        Page<PetComment> result = service.listByPet(1, 10, 1L);

        assertThat(result.getTotal()).isEqualTo(1);
        assertThat(result.getRecords()).hasSize(1);
        PetComment first = result.getRecords().get(0);
        assertThat(first.getUserName()).isEqualTo("user10");
        assertThat(first.getUserAvatar()).isEqualTo("/profile/avatar/10.jpg");
        assertThat(first.getReplies()).hasSize(1);
        assertThat(first.getReplies().get(0).getUserName()).isEqualTo("昵称11");
        assertThat(first.getReplies().get(0).getReplyToUserName()).isEqualTo("user10");
    }

    @Test
    void 宠物评论数据库分页返回空页时不查回复() {
        Page<PetComment> empty = new Page<>(2, 1, 2);
        empty.setRecords(List.of());
        when(commentMapper.selectPage(any(), any())).thenReturn(empty);

        Page<PetComment> result = service.listByPet(2, 1, 1L);

        assertThat(result.getTotal()).isEqualTo(2);
        assertThat(result.getRecords()).isEmpty();
        verify(commentMapper, never()).selectList(any());
    }

    @Test
    void 我的评论和回复我的评论填充宠物名称() {
        PetComment c = comment(1L, 0L, 10L, null);
        Page<PetComment> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(c));
        when(commentMapper.selectPage(any(), any())).thenReturn(page);
        when(userMapper.selectBatchIds(any())).thenReturn(List.of(user(10L, "user10", "昵称10")));
        when(petInfoMapper.selectById(1L)).thenReturn(pet());

        Page<PetComment> mine = service.listByUser(1, 10, 10L);
        Page<PetComment> replied = service.listRepliedToUser(1, 10, 10L);

        assertThat(mine.getRecords().get(0).getPetName()).isEqualTo("奶糖");
        assertThat(mine.getRecords().get(0).getUserName()).isEqualTo("昵称10");
        assertThat(replied.getRecords().get(0).getPetName()).isEqualTo("奶糖");
    }

    @Test
    void 发表顶级评论不触发通知并清空回复对象() {
        PetComment c = comment(1L, 0L, 2L, 99L);
        c.setParentId(null);
        when(petInfoMapper.selectById(1L)).thenReturn(pet());
        when(commentMapper.insert(c)).thenReturn(1);

        service.add(c);

        assertThat(c.getParentId()).isZero();
        assertThat(c.getStatus()).isEqualTo("active");
        assertThat(c.getReplyToUserId()).isNull();
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }

    @Test
    void 回复评论时通知父评论作者() {
        PetComment reply = comment(99L, 1L, 2L, null);
        PetComment parent = comment(1L, 0L, 3L, null);
        when(petInfoMapper.selectById(1L)).thenReturn(pet());
        when(commentMapper.selectById(1L)).thenReturn(parent);
        when(userMapper.selectById(3L)).thenReturn(user(3L, "author", "作者"));
        when(userMapper.selectById(2L)).thenReturn(user(2L, "replier", "回复者"));

        service.add(reply);

        assertThat(reply.getReplyToUserId()).isEqualTo(3L);
        verify(notificationService).create(3L, "COMMENT_REPLY", "回复者 回复了你的评论", "内容99", 99L);
    }

    @Test
    void 回复自己不发通知且回复者不存在时使用占位名() {
        PetComment self = comment(100L, 1L, 2L, 2L);
        PetComment parent = comment(1L, 0L, 3L, null);
        when(petInfoMapper.selectById(1L)).thenReturn(pet());
        when(commentMapper.selectById(1L)).thenReturn(parent);
        when(userMapper.selectById(2L)).thenReturn(user(2L, "replier", "回复者"));
        service.add(self);
        verify(notificationService, never()).create(any(), any(), any(), any(), any());

        PetComment other = comment(101L, 1L, 4L, 3L);
        when(userMapper.selectById(3L)).thenReturn(user(3L, "author", "作者"));
        when(userMapper.selectById(4L)).thenReturn(null);
        service.add(other);
        verify(notificationService).create(3L, "COMMENT_REPLY", "某用户 回复了你的评论", "内容101", 101L);
    }

    @Test
    void 回复的回复统一挂到顶级评论线程() {
        PetComment replyToReply = comment(102L, 2L, 5L, 4L);
        PetComment replyParent = comment(2L, 1L, 4L, 3L);
        when(petInfoMapper.selectById(1L)).thenReturn(pet());
        when(commentMapper.selectById(2L)).thenReturn(replyParent);
        when(userMapper.selectById(4L)).thenReturn(user(4L, "u4", "用户4"));
        when(userMapper.selectById(5L)).thenReturn(user(5L, "u5", "用户5"));

        service.add(replyToReply);

        assertThat(replyToReply.getParentId()).isEqualTo(1L);
        verify(notificationService).create(4L, "COMMENT_REPLY", "用户5 回复了你的评论", "内容102", 102L);
    }

    @Test
    void 发表评论校验内容宠物父评论与回复对象() {
        PetComment blank = comment(1L, 0L, 2L, null);
        blank.setContent("   ");
        assertThatThrownBy(() -> service.add(blank)).isInstanceOf(IllegalArgumentException.class);

        PetComment tooLong = comment(1L, 0L, 2L, null);
        tooLong.setContent("x".repeat(1001));
        assertThatThrownBy(() -> service.add(tooLong)).isInstanceOf(IllegalArgumentException.class);

        PetComment noPet = comment(1L, 0L, 2L, null);
        when(petInfoMapper.selectById(1L)).thenReturn(null);
        assertThatThrownBy(() -> service.add(noPet)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("宠物不存在");

        when(petInfoMapper.selectById(1L)).thenReturn(pet());
        PetComment badParent = comment(2L, 1L, 2L, null);
        when(commentMapper.selectById(1L)).thenReturn(null);
        assertThatThrownBy(() -> service.add(badParent)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("父评论");

        PetComment otherPetParent = comment(1L, 0L, 3L, null);
        otherPetParent.setPetId(2L);
        when(commentMapper.selectById(1L)).thenReturn(otherPetParent);
        assertThatThrownBy(() -> service.add(badParent)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("父评论");

        PetComment strangerTarget = comment(3L, 1L, 2L, 88L);
        PetComment validParent = comment(1L, 0L, 3L, null);
        when(commentMapper.selectById(1L)).thenReturn(validParent);
        assertThatThrownBy(() -> service.add(strangerTarget)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("回复对象");

        PetComment missingTarget = comment(4L, 1L, 2L, 3L);
        when(userMapper.selectById(3L)).thenReturn(null);
        assertThatThrownBy(() -> service.add(missingTarget)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("回复对象不存在");
    }

    @Test
    void 更新评论校验存在性归属与内容非空() {
        when(commentMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> service.update(99L, comment(99L, 0L, 2L, null), 2L, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("评论不存在");

        PetComment existing = comment(1L, 0L, 3L, null);
        when(commentMapper.selectById(1L)).thenReturn(existing);
        PetComment req = new PetComment();
        req.setContent("新内容");
        assertThatThrownBy(() -> service.update(1L, req, 2L, false))
                .isInstanceOf(AccessDeniedException.class);

        req.setContent("   ");
        assertThatThrownBy(() -> service.update(1L, req, 3L, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("评论内容不能为空");

        req.setContent("新内容");
        service.update(1L, req, 3L, false);
        assertThat(existing.getContent()).isEqualTo("新内容");
        verify(commentMapper).updateById(existing);

        req.setContent("管理员修改");
        service.update(1L, req, 1L, true);
        assertThat(existing.getContent()).isEqualTo("管理员修改");
    }

    @Test
    void 删除评论校验归属并级联删除回复与通知() {
        when(commentMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> service.delete(99L, 2L, false))
                .isInstanceOf(BusinessException.class);

        PetComment existing = comment(1L, 0L, 3L, null);
        when(commentMapper.selectById(1L)).thenReturn(existing);
        assertThatThrownBy(() -> service.delete(1L, 2L, false))
                .isInstanceOf(AccessDeniedException.class);

        PetComment reply = comment(2L, 1L, 4L, 3L);
        when(commentMapper.selectList(any())).thenReturn(List.of(reply), List.of());
        service.delete(1L, 3L, false);

        verify(commentMapper).deleteByIds(List.of(1L, 2L));
        verify(notificationService).deleteByRelatedIds(List.of(1L, 2L));
    }

    @Test
    void 删除评论递归清理多层回复子树() {
        PetComment existing = comment(1L, 0L, 3L, null);
        when(commentMapper.selectById(1L)).thenReturn(existing);
        PetComment level2 = comment(2L, 1L, 4L, 3L);
        PetComment level3 = comment(3L, 2L, 5L, 4L);
        when(commentMapper.selectList(any()))
                .thenReturn(List.of(level2), List.of(level3), List.of());

        service.delete(1L, 3L, false);

        verify(commentMapper).deleteByIds(List.of(1L, 2L, 3L));
        verify(notificationService).deleteByRelatedIds(List.of(1L, 2L, 3L));
    }

    @Test
    void 管理员可删除他人评论且按用户级联删除() {
        PetComment existing = comment(5L, 0L, 3L, null);
        when(commentMapper.selectById(5L)).thenReturn(existing);
        when(commentMapper.selectList(any())).thenReturn(List.of());

        service.delete(5L, 1L, true);

        verify(commentMapper).deleteByIds(List.of(5L));
        verify(notificationService).deleteByRelatedIds(List.of(5L));

        service.deleteByUserId(7L);
        verify(commentMapper).delete(any());
        verify(notificationService).deleteByRelatedIds(anyList());
    }
}
