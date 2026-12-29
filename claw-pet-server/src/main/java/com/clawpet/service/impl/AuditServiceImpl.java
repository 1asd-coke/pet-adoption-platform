package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.AuditLog;
import com.clawpet.entity.LoginLog;
import com.clawpet.mapper.AuditLogMapper;
import com.clawpet.mapper.LoginLogMapper;
import com.clawpet.service.AuditService;
import com.clawpet.util.PageLimits;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDate;

@Service
public class AuditServiceImpl implements AuditService {

    private static final int MAX_JSON_LENGTH = 60_000;

    private final AuditLogMapper auditLogMapper;
    private final LoginLogMapper loginLogMapper;
    private final ObjectMapper objectMapper;

    public AuditServiceImpl(AuditLogMapper auditLogMapper, LoginLogMapper loginLogMapper,
                            ObjectMapper objectMapper) {
        this.auditLogMapper = auditLogMapper;
        this.loginLogMapper = loginLogMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public void record(String action, String resourceType, Long resourceId, Object before, Object after) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        Long actorId = null;
        String actorRole = "";
        if (auth != null && auth.getPrincipal() instanceof Long id) {
            actorId = id;
            actorRole = auth.getAuthorities().stream()
                    .map(a -> a.getAuthority().replace("ROLE_", ""))
                    .findFirst().orElse("");
        }
        insertAudit(actorId, actorRole, action, resourceType, resourceId, before, after);
    }

    @Override
    public void recordAs(Long actorId, String actorRole, String action, String resourceType,
                         Long resourceId, Object before, Object after) {
        insertAudit(actorId, actorRole, action, resourceType, resourceId, before, after);
    }

    private void insertAudit(Long actorId, String actorRole, String action, String resourceType,
                             Long resourceId, Object before, Object after) {
        AuditLog log = new AuditLog();
        log.setActorId(actorId);
        log.setActorRole(truncate(actorRole, 20));
        log.setAction(truncate(action, 64));
        log.setResourceType(truncate(resourceType, 64));
        log.setResourceId(resourceId);
        log.setBeforeJson(toJson(before));
        log.setAfterJson(toJson(after));
        HttpServletRequest req = currentRequest();
        log.setIp(truncate(clientIp(req), 64));
        log.setUserAgent(truncate(req == null ? "" : req.getHeader("User-Agent"), 500));
        String requestId = MDC.get("requestId");
        if (requestId == null && req != null) requestId = req.getHeader("X-Request-Id");
        log.setRequestId(truncate(requestId == null ? "" : requestId, 64));
        auditLogMapper.insert(log);
    }

    @Override
    public void logLogin(Long userId, String username, String ip, String userAgent, boolean success, String reason) {
        LoginLog log = new LoginLog();
        log.setUserId(userId);
        log.setUsername(truncate(username == null ? "" : username, 80));
        log.setIp(truncate(ip == null ? "" : ip, 64));
        log.setUserAgent(truncate(userAgent == null ? "" : userAgent, 500));
        log.setSuccess(success ? 1 : 0);
        log.setReason(truncate(reason == null ? "" : reason, 200));
        loginLogMapper.insert(log);
    }

    @Override
    public Page<AuditLog> listAudit(int page, int size, String action, Long actorId, LocalDate from, LocalDate to) {
        Page<AuditLog> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        LambdaQueryWrapper<AuditLog> qw = new LambdaQueryWrapper<AuditLog>()
                .eq(action != null && !action.isBlank(), AuditLog::getAction, action)
                .eq(actorId != null, AuditLog::getActorId, actorId)
                .ge(from != null, AuditLog::getCreatedAt, from == null ? null : from.atStartOfDay())
                .lt(to != null, AuditLog::getCreatedAt, to == null ? null : to.plusDays(1).atStartOfDay())
                .orderByDesc(AuditLog::getCreatedAt)
                .orderByDesc(AuditLog::getId);
        return auditLogMapper.selectPage(p, qw);
    }

    @Override
    public Page<LoginLog> listLogin(int page, int size, Boolean success) {
        Page<LoginLog> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        LambdaQueryWrapper<LoginLog> qw = new LambdaQueryWrapper<LoginLog>()
                .eq(success != null, LoginLog::getSuccess, success == null ? null : (success ? 1 : 0))
                .orderByDesc(LoginLog::getCreatedAt)
                .orderByDesc(LoginLog::getId);
        return loginLogMapper.selectPage(p, qw);
    }

    private String toJson(Object value) {
        if (value == null) return null;
        try {
            String json = value instanceof String s ? s : objectMapper.writeValueAsString(value);
            return truncate(json, MAX_JSON_LENGTH);
        } catch (Exception e) {
            return "{\"error\":\"serialize_failed\"}";
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            return sra.getRequest();
        }
        return null;
    }

    public static String clientIp(HttpServletRequest request) {
        if (request == null) return "";
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            int comma = xff.indexOf(',');
            return (comma > 0 ? xff.substring(0, comma) : xff).trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) return realIp.trim();
        return request.getRemoteAddr() == null ? "" : request.getRemoteAddr();
    }
}
