package com.clawpet.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.User;

import java.util.Map;

public interface TrustAdminService {
    Map<String, Object> overview();
    Page<Map<String, Object>> listRealNameRequests(int page, int size, String status);
    Map<String, Object> getRealNameDetail(Long userId, Long adminId);
    User reviewRealName(Long userId, String status, String remark, Long adminId);
}
