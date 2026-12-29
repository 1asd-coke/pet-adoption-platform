package com.clawpet.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.AuditLog;
import com.clawpet.entity.LoginLog;

import java.time.LocalDate;

public interface AuditService {
    void record(String action, String resourceType, Long resourceId, Object before, Object after);
    void recordAs(Long actorId, String actorRole, String action, String resourceType,
                  Long resourceId, Object before, Object after);
    void logLogin(Long userId, String username, String ip, String userAgent, boolean success, String reason);
    Page<AuditLog> listAudit(int page, int size, String action, Long actorId, LocalDate from, LocalDate to);
    Page<LoginLog> listLogin(int page, int size, Boolean success);
}
