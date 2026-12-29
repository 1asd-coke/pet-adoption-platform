package com.clawpet.websocket;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class NotificationWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(NotificationWebSocketHandler.class);
    private static final String WS_TICKET_PREFIX = "ws:ticket:";

    /** userId -> 该用户的多个 WebSocket 连接（多标签/多设备） */
    private final Map<Long, Set<WebSocketSession>> sessions = new ConcurrentHashMap<>();

    private final StringRedisTemplate redisTemplate;

    public NotificationWebSocketHandler(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        URI uri = session.getUri();
        if (uri == null) {
            closeSession(session, CloseStatus.BAD_DATA);
            return;
        }
        String ticket = queryParam(uri.getQuery(), "ticket");
        if (ticket == null || ticket.isBlank()) {
            closeSession(session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        // 一次性票据：验证成功后立即删除，避免 URL 里的凭证被重放
        String userIdValue = redisTemplate.opsForValue().getAndDelete(WS_TICKET_PREFIX + ticket);
        if (userIdValue == null) {
            log.warn("WebSocket 连接失败：票据无效或已过期");
            closeSession(session, CloseStatus.POLICY_VIOLATION);
            return;
        }
        Long userId;
        try {
            userId = Long.valueOf(userIdValue);
        } catch (NumberFormatException e) {
            closeSession(session, CloseStatus.BAD_DATA);
            return;
        }

        sessions.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet()).add(session);
        log.info("WebSocket 连接成功：userId={}, sessionId={}", userId, session.getId());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.entrySet().removeIf(entry -> {
            Set<WebSocketSession> set = entry.getValue();
            set.remove(session);
            return set.isEmpty();
        });
        log.info("WebSocket 断开：sessionId={}, status={}", session.getId(), status);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // 暂不处理客户端发来的消息
    }

    /** 向指定用户的所有在线连接推送通知消息 */
    public void sendNotification(Long userId, String messageJson) {
        Set<WebSocketSession> userSessions = sessions.get(userId);
        if (userSessions == null || userSessions.isEmpty()) {
            return;
        }
        for (WebSocketSession session : userSessions) {
            if (session.isOpen()) {
                try {
                    session.sendMessage(new TextMessage(messageJson));
                } catch (Exception e) {
                    log.error("WebSocket 推送失败：userId={}, sessionId={}", userId, session.getId(), e);
                    userSessions.remove(session);
                }
            } else {
                userSessions.remove(session);
            }
        }
        if (userSessions.isEmpty()) {
            sessions.remove(userId, userSessions);
        }
    }

    private String queryParam(String query, String name) {
        if (query == null || query.isBlank()) return null;
        for (String pair : query.split("&")) {
            int idx = pair.indexOf('=');
            String key = idx >= 0 ? pair.substring(0, idx) : pair;
            if (!name.equals(key)) continue;
            String value = idx >= 0 ? pair.substring(idx + 1) : "";
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        }
        return null;
    }

    private void closeSession(WebSocketSession session, CloseStatus status) {
        try {
            session.close(status);
        } catch (Exception ignored) {
        }
    }
}
