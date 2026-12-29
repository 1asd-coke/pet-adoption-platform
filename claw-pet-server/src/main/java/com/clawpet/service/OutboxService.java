package com.clawpet.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.entity.NotificationOutbox;

public interface OutboxService {
    Long enqueue(String channel, String recipient, String title, String content, Long notificationId);
    int processPending();
    Page<NotificationOutbox> list(int page, int size, String status);
    void retry(Long id);
}
