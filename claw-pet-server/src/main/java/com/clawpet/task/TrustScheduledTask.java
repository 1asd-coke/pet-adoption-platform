package com.clawpet.task;

import com.clawpet.service.FollowupPlanService;
import com.clawpet.service.OutboxService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 信任闭环定时任务：回访逾期/提醒 + 通知 Outbox 重试 */
@Component
public class TrustScheduledTask {

    private static final Logger log = LoggerFactory.getLogger(TrustScheduledTask.class);

    private final FollowupPlanService followupPlanService;
    private final OutboxService outboxService;

    public TrustScheduledTask(FollowupPlanService followupPlanService, OutboxService outboxService) {
        this.followupPlanService = followupPlanService;
        this.outboxService = outboxService;
    }

    @Scheduled(cron = "${trust.followup-reminder-cron:0 0 9 * * ?}")
    public void remindFollowups() {
        try {
            int reminded = followupPlanService.markOverdueAndRemind();
            if (reminded > 0) log.info("回访提醒任务完成，发送提醒 {} 条", reminded);
        } catch (Exception e) {
            log.error("回访提醒任务执行失败", e);
        }
    }

    @Scheduled(fixedDelayString = "${trust.outbox-interval-ms:60000}")
    public void processOutbox() {
        try {
            int processed = outboxService.processPending();
            if (processed > 0) log.info("Outbox 处理完成，处理 {} 条", processed);
        } catch (Exception e) {
            log.error("Outbox 处理失败", e);
        }
    }
}
