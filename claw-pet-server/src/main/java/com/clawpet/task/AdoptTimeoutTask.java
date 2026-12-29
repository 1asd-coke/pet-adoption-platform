package com.clawpet.task;

import com.clawpet.service.AdoptService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 待审核领养申请超时释放：超过配置天数未审核自动标记 expired 并释放宠物。
 */
@Component
public class AdoptTimeoutTask {

    private static final Logger log = LoggerFactory.getLogger(AdoptTimeoutTask.class);

    private final AdoptService adoptService;

    @Value("${adopt.timeout-days:7}")
    private int timeoutDays;

    public AdoptTimeoutTask(AdoptService adoptService) {
        this.adoptService = adoptService;
    }

    @Scheduled(cron = "${adopt.timeout-cron:0 0/30 * * * ?}")
    public void expirePendingApplications() {
        int expired = adoptService.expirePending(timeoutDays);
        if (expired > 0) {
            log.info("领养申请超时释放完成：过期 {} 条", expired);
        }
    }
}
