package com.clawpet.websocket;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.net.URI;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationWebSocketHandlerTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;
    @Mock
    private WebSocketSession session;

    private NotificationWebSocketHandler handler;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(session.getId()).thenReturn("s1");
        handler = new NotificationWebSocketHandler(redisTemplate);
    }

    @Test
    void 无效票据拒绝连接() throws Exception {
        when(session.getUri()).thenReturn(URI.create("ws://localhost/ws/notification?ticket=bad"));
        when(valueOps.getAndDelete("ws:ticket:bad")).thenReturn(null);

        handler.afterConnectionEstablished(session);

        verify(session).close(CloseStatus.POLICY_VIOLATION);
    }

    @Test
    void 一次性票据连接成功并支持同一用户多连接() throws Exception {
        when(session.getUri()).thenReturn(URI.create("ws://localhost/ws/notification?ticket=ok"));
        when(valueOps.getAndDelete("ws:ticket:ok")).thenReturn("2");
        when(session.isOpen()).thenReturn(true);

        handler.afterConnectionEstablished(session);
        handler.sendNotification(2L, "{\"type\":\"NEW_NOTIFICATION\"}");

        verify(session).sendMessage(any(TextMessage.class));
    }

    @Test
    void 同一用户多会话各自收到消息且关闭其一不影响另一个() throws Exception {
        WebSocketSession second = org.mockito.Mockito.mock(WebSocketSession.class);
        when(session.getUri()).thenReturn(URI.create("ws://localhost/ws/notification?ticket=t1"));
        when(second.getUri()).thenReturn(URI.create("ws://localhost/ws/notification?ticket=t2"));
        when(valueOps.getAndDelete("ws:ticket:t1")).thenReturn("2");
        when(valueOps.getAndDelete("ws:ticket:t2")).thenReturn("2");
        when(session.isOpen()).thenReturn(true);
        when(second.isOpen()).thenReturn(true);
        when(second.getId()).thenReturn("s2");

        handler.afterConnectionEstablished(session);
        handler.afterConnectionEstablished(second);
        handler.sendNotification(2L, "{\"type\":\"NEW_NOTIFICATION\"}");

        verify(session).sendMessage(any(TextMessage.class));
        verify(second).sendMessage(any(TextMessage.class));

        handler.afterConnectionClosed(session, CloseStatus.NORMAL);
        handler.sendNotification(2L, "{\"type\":\"UNREAD_COUNT\"}");

        verify(second, org.mockito.Mockito.times(2)).sendMessage(any(TextMessage.class));
    }

    @Test
    void 票据缺失不消费Redis也不连接() throws Exception {
        when(session.getUri()).thenReturn(URI.create("ws://localhost/ws/notification?token=xxx"));

        handler.afterConnectionEstablished(session);

        verify(valueOps, never()).getAndDelete(any());
        verify(session).close(CloseStatus.POLICY_VIOLATION);
    }
}
