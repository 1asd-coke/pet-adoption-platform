package com.clawpet.controller;

import com.clawpet.common.Result;
import com.clawpet.entity.FollowupPlan;
import com.clawpet.service.AuditService;
import com.clawpet.service.FollowupPlanService;
import com.clawpet.service.OutboxService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 回访计划：用户查看回访时间线，管理员完成回访与触发提醒任务 */
@RestController
public class FollowupPlanController {

    private final FollowupPlanService followupPlanService;
    private final OutboxService outboxService;
    private final AuditService auditService;

    public FollowupPlanController(FollowupPlanService followupPlanService,
                                  OutboxService outboxService,
                                  AuditService auditService) {
        this.followupPlanService = followupPlanService;
        this.outboxService = outboxService;
        this.auditService = auditService;
    }

    @GetMapping("/api/followup-plans/my")
    public Result<List<FollowupPlan>> my(Authentication authentication) {
        Long userId = (Long) authentication.getPrincipal();
        return Result.success(followupPlanService.listByUser(userId));
    }

    @GetMapping("/api/admin/followup-plans")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Page<FollowupPlan>> adminList(@RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "10") int size,
                                                @RequestParam(required = false) String status) {
        return Result.success(followupPlanService.listAdmin(page, size, status));
    }

    @PostMapping("/api/admin/followup-plans/{id}/complete")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<FollowupPlan> complete(Authentication authentication,
                                         @PathVariable Long id,
                                         @RequestBody Map<String, String> body) {
        Long operatorId = (Long) authentication.getPrincipal();
        String content = body == null ? null : body.get("content");
        String images = body == null ? null : body.get("images");
        return Result.success("回访已完成", followupPlanService.complete(id, content, images, operatorId));
    }

    @PostMapping("/api/admin/followup-plans/run-reminders")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Map<String, Object>> runReminders() {
        int reminded = followupPlanService.markOverdueAndRemind();
        int outboxProcessed = outboxService.processPending();
        auditService.record("RUN_FOLLOWUP_REMINDERS", "FOLLOWUP_PLAN", null, null,
                Map.of("reminded", reminded, "outboxProcessed", outboxProcessed));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reminded", reminded);
        data.put("outboxProcessed", outboxProcessed);
        return Result.success("提醒任务已执行", data);
    }
}
