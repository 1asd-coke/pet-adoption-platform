package com.clawpet.service.impl;

import com.clawpet.util.MaskUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LoggingOutboxSender implements OutboxSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingOutboxSender.class);

    @Value("${app.notify.dev-mode:true}")
    private boolean devMode;

    @Override
    public boolean send(String channel, String recipient, String title, String content) {
        if (!devMode) {
            throw new IllegalStateException("未配置短信/邮件服务商（生产环境请接入并关闭 dev-mode）");
        }
        log.info("[Outbox 模拟发送] channel={} recipient={} title={}",
                channel, MaskUtil.maskRecipient(channel, recipient), title);
        return true;
    }
}
