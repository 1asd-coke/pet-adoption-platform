package com.clawpet.service;

public interface SmsService {
    /** 发送验证码；开发模式返回 devCode 供测试/演示，生产模式返回 null */
    String sendCode(String phone, String scene);
    /** 校验并消费验证码，失败抛业务异常 */
    void verifyCode(String phone, String scene, String code);
}
