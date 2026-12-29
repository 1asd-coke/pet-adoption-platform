package com.clawpet.service.impl;

/** 短信/邮件通道发送器；开发模式使用日志模拟，生产接入服务商实现 */
public interface OutboxSender {
    boolean send(String channel, String recipient, String title, String content) throws Exception;
}
