package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.Notification;
import com.clawpet.mapper.NotificationMapper;
import com.clawpet.mapper.PetCommentMapper;
import com.clawpet.websocket.NotificationWebSocketHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceImplTest {

    @Mock
    private NotificationMapper notificationMapper;
    @Mock
    private PetCommentMapper petCommentMapper;
    @Mock
    private NotificationWebSocketHandler webSocketHandler;

    private NotificationServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Notification.class);
    }

    @BeforeEach
    void setUp() {
        service = new NotificationServiceImpl(notificationMapper, petCommentMapper,
                webSocketHandler, new ObjectMapper());
    }

    @Test
    void 创建评论回复通知并推送两条WebSocket消息() {
        when(notificationMapper.insert(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(5L);
            return 1;
        });
        when(petCommentMapper.selectPetIdById(5L)).thenReturn(8L);
        when(notificationMapper.selectCount(any())).thenReturn(3L);

        service.create(2L, "COMMENT_REPLY", "回复标题", "回复内容", 5L);

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notificationMapper).insert(saved.capture());
        assertThat(saved.getValue().getIsRead()).isZero();
        assertThat(saved.getValue().getUserId()).isEqualTo(2L);

        ArgumentCaptor<String> messages = ArgumentCaptor.forClass(String.class);
        verify(webSocketHandler, times(2)).sendNotification(eq(2L), messages.capture());
        assertThat(messages.getAllValues().get(0))
                .contains("\"type\":\"NEW_NOTIFICATION\"")
                .contains("\"typeLabel\":\"评论回复\"")
                .contains("\"petId\":8");
        assertThat(messages.getAllValues().get(1))
                .contains("\"type\":\"UNREAD_COUNT\"")
                .contains("\"count\":3");
    }

    @Test
    void 其他类型通知不查询评论关联宠物() {
        when(notificationMapper.insert(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(6L);
            return 1;
        });
        when(notificationMapper.selectCount(any())).thenReturn(1L);

        service.create(2L, "ADOPT_RESULT", "领养申请已通过", "通过", 9L);

        verify(petCommentMapper, never()).selectPetIdById(any());
        verify(webSocketHandler, times(2)).sendNotification(eq(2L), anyString());
    }

    @Test
    void 通知列表填充类型标签与关联宠物() {
        Notification commentReply = new Notification();
        commentReply.setId(1L);
        commentReply.setUserId(2L);
        commentReply.setType("COMMENT_REPLY");
        commentReply.setRelatedId(5L);
        Notification adoptResult = new Notification();
        adoptResult.setId(2L);
        adoptResult.setUserId(2L);
        adoptResult.setType("ADOPT_RESULT");
        adoptResult.setRelatedId(9L);
        Page<Notification> page = new Page<>(1, 10, 2);
        page.setRecords(List.of(commentReply, adoptResult));
        when(notificationMapper.selectPage(any(), any())).thenReturn(page);
        when(petCommentMapper.selectPetIdById(5L)).thenReturn(8L);

        Page<Notification> result = service.listByUser(2L, 1, 10);

        assertThat(result.getRecords().get(0).getTypeLabel()).isEqualTo("评论回复");
        assertThat(result.getRecords().get(0).getPetId()).isEqualTo(8L);
        assertThat(result.getRecords().get(1).getTypeLabel()).isEqualTo("领养结果");
    }

    @Test
    void 未读数已读全部已读与删除通知() {
        when(notificationMapper.selectCount(any())).thenReturn(4L);
        assertThat(service.unreadCount(2L)).isEqualTo(4L);

        Notification n = new Notification();
        n.setId(1L);
        n.setUserId(2L);
        n.setIsRead(0);
        when(notificationMapper.selectOne(any())).thenReturn(n);
        service.markRead(1L, 2L);
        assertThat(n.getIsRead()).isEqualTo(1);
        verify(notificationMapper).updateById(n);

        when(notificationMapper.selectOne(any())).thenReturn(null);
        service.markRead(99L, 2L);

        service.markAllRead(2L);
        verify(notificationMapper).update(org.mockito.ArgumentMatchers.isNull(), any());

        service.delete(1L, 2L);
        verify(notificationMapper).delete(any());
    }

    @Test
    void 按关联ID删除通知空列表直接返回() {
        service.deleteByRelatedIds(null);
        service.deleteByRelatedIds(List.of());
        verify(notificationMapper, never()).delete(any());

        service.deleteByRelatedIds(List.of(1L, 2L));
        verify(notificationMapper).delete(any());
    }
}
