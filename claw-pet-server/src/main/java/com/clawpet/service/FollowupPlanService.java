package com.clawpet.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.FollowupPlan;

import java.util.List;

public interface FollowupPlanService {
    List<FollowupPlan> listByUser(Long userId);
    Page<FollowupPlan> listAdmin(int page, int size, String status);
    FollowupPlan complete(Long planId, String content, String images, Long operatorId);
    int markOverdueAndRemind();
}
