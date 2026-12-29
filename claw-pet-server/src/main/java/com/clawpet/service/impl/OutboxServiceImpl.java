package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.common.BusinessException;
import com.clawpet.entity.NotificationOutbox;
import com.clawpet.mapper.NotificationOutboxMapper;
import com.clawpet.service.OutboxService;
import com.clawpet.util.PageLimits;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
public class OutboxServiceImpl implements OutboxService {

    private static final int MAX_RETRY = 3;
    private static final Set<String> CHANNELS = Set.of("sms", "email", "in_app");

    private final NotificationOutboxMapper outboxMapper;
    private final OutboxSender outboxSender;

    public OutboxServiceImpl(NotificationOutboxMapper outboxMapper, OutboxSender outboxSender) {
        this.outboxMapper = outboxMapper;
        this.outboxSender = outboxSender;
    }

    @Override
    public Long enqueue(String channel, String recipient, String title, String content, Long notificationId) {
        if (channel == null || !CHANNELS.contains(channel)) {
            throw BusinessException.badRequest("不支持的通知渠道");
        }
        if (recipient == null || recipient.isBlank()) {
            throw BusinessException.badRequest("通知接收地址不能为空");
        }
        NotificationOutbox outbox = new NotificationOutbox();
        outbox.setNotificationId(notificationId);
        outbox.setChannel(channel);
        outbox.setRecipient(recipient.trim());
        outbox.setTitle(title == null ? "" : title);
        outbox.setContent(content == null ? "" : content);
        outbox.setStatus("pending");
        outbox.setRetryCount(0);
        outbox.setNextRetryAt(LocalDateTime.now());
        outbox.setError("");
        outboxMapper.insert(outbox);
        return outbox.getId();
    }

    @Override
    public int processPending() {
        LocalDateTime now = LocalDateTime.now();
        List<NotificationOutbox> pending = outboxMapper.selectList(
                new LambdaQueryWrapper<NotificationOutbox>()
                        .eq(NotificationOutbox::getStatus, "pending")
                        .le(NotificationOutbox::getNextRetryAt, now)
                        .orderByAsc(NotificationOutbox::getNextRetryAt)
                        .orderByAsc(NotificationOutbox::getId)
                        .last("LIMIT 100"));
        int processed = 0;
        for (NotificationOutbox item : pending) {
            processed++;
            try {
                outboxSender.send(item.getChannel(), item.getRecipient(), item.getTitle(), item.getContent());
                item.setStatus("sent");
                item.setError("");
            } catch (Exception e) {
                int retries = item.getRetryCount() == null ? 0 : item.getRetryCount();
                retries++;
                item.setRetryCount(retries);
                item.setError(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                if (item.getError().length() > 500) item.setError(item.getError().substring(0, 500));
                if (retries >= MAX_RETRY) {
                    item.setStatus("failed");
                } else {
                    item.setStatus("pending");
                    item.setNextRetryAt(now.plusMinutes(1L << retries));
                }
            }
            outboxMapper.updateById(item);
        }
        return processed;
    }

    @Override
    public Page<NotificationOutbox> list(int page, int size, String status) {
        Page<NotificationOutbox> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        return outboxMapper.selectPage(p, new LambdaQueryWrapper<NotificationOutbox>()
                .eq(status != null && !status.isBlank(), NotificationOutbox::getStatus, status)
                .orderByDesc(NotificationOutbox::getCreatedAt)
                .orderByDesc(NotificationOutbox::getId));
    }

    @Override
    public void retry(Long id) {
        NotificationOutbox item = outboxMapper.selectById(id);
        if (item == null) throw BusinessException.notFound("Outbox 记录不存在");
        item.setStatus("pending");
        item.setRetryCount(0);
        item.setNextRetryAt(LocalDateTime.now());
        item.setError("");
        outboxMapper.updateById(item);
    }
}
