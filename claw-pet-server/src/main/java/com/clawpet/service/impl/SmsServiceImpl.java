package com.clawpet.service.impl;

import com.clawpet.common.BusinessException;
import com.clawpet.service.SmsService;
import com.clawpet.util.MaskUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Set;

@Service
public class SmsServiceImpl implements SmsService {

    private static final Logger log = LoggerFactory.getLogger(SmsServiceImpl.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> SCENES = Set.of("login", "register", "bind");
    private static final Duration CODE_TTL = Duration.ofMinutes(5);
    private static final Duration COOLDOWN = Duration.ofSeconds(60);

    private final StringRedisTemplate redisTemplate;

    @Value("${app.sms.dev-mode:true}")
    private boolean devMode;

    public SmsServiceImpl(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public String sendCode(String phone, String scene) {
        String normalized = validatePhone(phone);
        validateScene(scene);
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent("sms:cooldown:" + scene + ":" + normalized, "1", COOLDOWN);
        if (Boolean.FALSE.equals(acquired)) {
            throw BusinessException.badRequest("验证码发送过于频繁，请 60 秒后再试");
        }
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        redisTemplate.opsForValue().set("sms:code:" + scene + ":" + normalized, code, CODE_TTL);
        log.info("发送短信验证码 phone={} scene={} devMode={}", MaskUtil.maskPhone(normalized), scene, devMode);
        return devMode ? code : null;
    }

    @Override
    public void verifyCode(String phone, String scene, String code) {
        String normalized = validatePhone(phone);
        validateScene(scene);
        if (code == null || code.isBlank()) {
            throw BusinessException.badRequest("验证码不能为空");
        }
        String key = "sms:code:" + scene + ":" + normalized;
        String expected = redisTemplate.opsForValue().get(key);
        if (expected == null || !expected.equals(code.trim())) {
            throw BusinessException.badRequest("验证码错误或已过期");
        }
        redisTemplate.delete(key);
    }

    public static String validatePhone(String phone) {
        if (phone == null || !phone.trim().matches("^1[3-9]\\d{9}$")) {
            throw BusinessException.badRequest("手机号格式不正确");
        }
        return phone.trim();
    }

    private static void validateScene(String scene) {
        if (scene == null || !SCENES.contains(scene)) {
            throw BusinessException.badRequest("验证码场景不合法");
        }
    }
}
