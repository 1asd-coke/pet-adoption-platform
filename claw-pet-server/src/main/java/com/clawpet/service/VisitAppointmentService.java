package com.clawpet.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.VisitAppointment;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface VisitAppointmentService {
    VisitAppointment create(Long userId, VisitAppointment req);

    List<VisitAppointment> listByUser(Long userId);

    VisitAppointment cancel(Long id, Long userId);

    List<Map<String, Object>> slots(LocalDate date);

    Page<VisitAppointment> listAdmin(int page, int size, String status);

    VisitAppointment review(Long id, String status, String remark, Long adminId);
}
