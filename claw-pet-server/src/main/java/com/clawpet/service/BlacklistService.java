package com.clawpet.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.Blacklist;

import java.time.LocalDateTime;

public interface BlacklistService {
    boolean isBlacklisted(Long userId);
    Blacklist add(Long userId, String reason, String evidence, Long createdBy, LocalDateTime expiresAt);
    void remove(Long id);
    Page<Blacklist> list(int page, int size);
}
