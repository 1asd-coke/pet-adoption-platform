package com.clawpet.controller;

import com.clawpet.common.Result;
import com.clawpet.entity.VisitAppointment;
import com.clawpet.service.VisitAppointmentService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 探访预约：用户预约/取消/查看时段，管理员审核与登记完成 */
@RestController
public class VisitAppointmentController {

    private final VisitAppointmentService appointmentService;

    public VisitAppointmentController(VisitAppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    @PostMapping("/api/visit-appointments")
    public Result<VisitAppointment> create(Authentication authentication,
                                           @RequestBody VisitAppointment req) {
        Long userId = (Long) authentication.getPrincipal();
        return Result.success("预约已提交", appointmentService.create(userId, req));
    }

    @GetMapping("/api/visit-appointments/my")
    public Result<List<VisitAppointment>> my(Authentication authentication) {
        Long userId = (Long) authentication.getPrincipal();
        return Result.success(appointmentService.listByUser(userId));
    }

    @PutMapping("/api/visit-appointments/{id}/cancel")
    public Result<VisitAppointment> cancel(Authentication authentication, @PathVariable Long id) {
        Long userId = (Long) authentication.getPrincipal();
        return Result.success("预约已取消", appointmentService.cancel(id, userId));
    }

    @GetMapping("/api/visit-appointments/slots")
    public Result<List<Map<String, Object>>> slots(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.success(appointmentService.slots(date));
    }

    @GetMapping("/api/admin/visit-appointments")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Page<VisitAppointment>> adminList(@RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "10") int size,
                                                    @RequestParam(required = false) String status) {
        return Result.success(appointmentService.listAdmin(page, size, status));
    }

    @PutMapping("/api/admin/visit-appointments/{id}/review")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<VisitAppointment> review(Authentication authentication, @PathVariable Long id,
                                           @RequestBody Map<String, String> body) {
        Long adminId = (Long) authentication.getPrincipal();
        String status = body == null ? null : body.get("status");
        String remark = body == null ? null : body.get("remark");
        return Result.success("预约状态已更新", appointmentService.review(id, status, remark, adminId));
    }
}
