package com.clawpet.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.common.BusinessException;
import com.clawpet.common.Result;
import com.clawpet.entity.AgreementTemplate;
import com.clawpet.entity.AuditLog;
import com.clawpet.entity.Blacklist;
import com.clawpet.entity.LoginLog;
import com.clawpet.entity.NotificationOutbox;
import com.clawpet.entity.User;
import com.clawpet.service.AgreementService;
import com.clawpet.service.AuditService;
import com.clawpet.service.BlacklistService;
import com.clawpet.service.ExportService;
import com.clawpet.service.OutboxService;
import com.clawpet.service.TrustAdminService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/** 信任闭环管理端：运营看板、实名审核、黑名单、审计/登录日志、Outbox、数据导出、协议模板 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class TrustAdminController {

    private final TrustAdminService trustAdminService;
    private final BlacklistService blacklistService;
    private final AuditService auditService;
    private final OutboxService outboxService;
    private final ExportService exportService;
    private final AgreementService agreementService;

    public TrustAdminController(TrustAdminService trustAdminService,
                                BlacklistService blacklistService,
                                AuditService auditService,
                                OutboxService outboxService,
                                ExportService exportService,
                                AgreementService agreementService) {
        this.trustAdminService = trustAdminService;
        this.blacklistService = blacklistService;
        this.auditService = auditService;
        this.outboxService = outboxService;
        this.exportService = exportService;
        this.agreementService = agreementService;
    }

    @GetMapping("/trust/overview")
    public Result<Map<String, Object>> overview() {
        return Result.success(trustAdminService.overview());
    }

    @GetMapping("/real-name/requests")
    public Result<Page<Map<String, Object>>> realNameRequests(@RequestParam(defaultValue = "1") int page,
                                                              @RequestParam(defaultValue = "10") int size,
                                                              @RequestParam(required = false) String status) {
        return Result.success(trustAdminService.listRealNameRequests(page, size, status));
    }

    @GetMapping("/real-name/{userId}")
    public Result<Map<String, Object>> realNameDetail(Authentication authentication, @PathVariable Long userId) {
        Long adminId = (Long) authentication.getPrincipal();
        return Result.success(trustAdminService.getRealNameDetail(userId, adminId));
    }

    @PutMapping("/real-name/{userId}/review")
    public Result<User> reviewRealName(Authentication authentication, @PathVariable Long userId,
                                       @RequestBody Map<String, String> body) {
        Long adminId = (Long) authentication.getPrincipal();
        String status = body == null ? null : body.get("status");
        String remark = body == null ? null : body.get("remark");
        return Result.success("审核完成", trustAdminService.reviewRealName(userId, status, remark, adminId));
    }

    @GetMapping("/blacklist")
    public Result<Page<Blacklist>> blacklist(@RequestParam(defaultValue = "1") int page,
                                             @RequestParam(defaultValue = "10") int size) {
        return Result.success(blacklistService.list(page, size));
    }

    @PostMapping("/blacklist")
    public Result<Blacklist> addBlacklist(Authentication authentication, @RequestBody Map<String, Object> body) {
        Long adminId = (Long) authentication.getPrincipal();
        if (body == null || body.get("userId") == null) throw BusinessException.badRequest("用户ID不能为空");
        Long userId;
        try {
            userId = Long.valueOf(body.get("userId").toString());
        } catch (NumberFormatException e) {
            throw BusinessException.badRequest("用户ID格式不正确");
        }
        String reason = body.get("reason") == null ? null : body.get("reason").toString();
        String evidence = body.get("evidence") == null ? null : body.get("evidence").toString();
        LocalDateTime expiresAt = parseExpiresAt(body.get("expiresAt"));
        Blacklist item = blacklistService.add(userId, reason, evidence, adminId, expiresAt);
        auditService.record("ADD_BLACKLIST", "BLACKLIST", item.getId(), null, Map.of(
                "userId", userId, "reason", item.getReason()));
        return Result.success("已加入黑名单", item);
    }

    private static LocalDateTime parseExpiresAt(Object raw) {
        if (raw == null) return null;
        String text = raw.toString().trim();
        if (text.isEmpty()) return null;
        try {
            return LocalDateTime.parse(text.replace(" ", "T"));
        } catch (Exception ignored) {
            try {
                return LocalDate.parse(text).atTime(23, 59, 59);
            } catch (Exception e) {
                throw BusinessException.badRequest("到期时间格式不正确，应为 yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss");
            }
        }
    }

    @DeleteMapping("/blacklist/{id}")
    public Result<Void> removeBlacklist(@PathVariable Long id) {
        blacklistService.remove(id);
        auditService.record("REMOVE_BLACKLIST", "BLACKLIST", id, null, null);
        return Result.success("已移出黑名单", null);
    }

    @GetMapping("/audit-logs")
    public Result<Page<AuditLog>> auditLogs(@RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "10") int size,
                                            @RequestParam(required = false) String action,
                                            @RequestParam(required = false) Long actorId,
                                            @RequestParam(required = false) String from,
                                            @RequestParam(required = false) String to) {
        return Result.success(auditService.listAudit(page, size, action, actorId,
                parseDate(from, "开始日期"), parseDate(to, "结束日期")));
    }

    private static LocalDate parseDate(String raw, String label) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception e) {
            throw BusinessException.badRequest(label + "格式不正确，应为 yyyy-MM-dd");
        }
    }

    @GetMapping("/login-logs")
    public Result<Page<LoginLog>> loginLogs(@RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "10") int size,
                                            @RequestParam(required = false) Boolean success) {
        return Result.success(auditService.listLogin(page, size, success));
    }

    @GetMapping("/outbox")
    public Result<Page<NotificationOutbox>> outbox(@RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "10") int size,
                                                   @RequestParam(required = false) String status) {
        return Result.success(outboxService.list(page, size, status));
    }

    @PostMapping("/outbox/{id}/retry")
    public Result<Void> retryOutbox(@PathVariable Long id) {
        outboxService.retry(id);
        auditService.record("RETRY_OUTBOX", "NOTIFICATION_OUTBOX", id, null, null);
        return Result.success("已重新加入发送队列", null);
    }

    @GetMapping("/export/{type}")
    public ResponseEntity<byte[]> export(@PathVariable String type) {
        byte[] bytes = exportService.exportCsv(type);
        auditService.record("EXPORT_DATA", "EXPORT", null, null, Map.of("type", type));
        String filename = "clawpet-" + type + "-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")) + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(bytes);
    }

    @GetMapping("/agreement-templates")
    public Result<List<AgreementTemplate>> templates() {
        return Result.success(agreementService.listTemplates());
    }

    @PostMapping("/agreement-templates")
    public Result<AgreementTemplate> createTemplate(@RequestBody Map<String, String> body) {
        String version = body == null ? null : body.get("version");
        String title = body == null ? null : body.get("title");
        String content = body == null ? null : body.get("content");
        return Result.success("模板已创建", agreementService.createTemplate(version, title, content));
    }
}
