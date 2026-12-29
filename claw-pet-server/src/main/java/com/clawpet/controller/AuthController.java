package com.clawpet.controller;

import com.clawpet.common.BusinessException;
import com.clawpet.common.Result;
import com.clawpet.dto.LoginRequest;
import com.clawpet.dto.LoginResponse;
import com.clawpet.entity.User;
import com.clawpet.service.AuditService;
import com.clawpet.service.AuthService;
import com.clawpet.service.SmsService;
import com.clawpet.service.impl.AuditServiceImpl;
import com.clawpet.util.CaptchaUtil;
import com.clawpet.util.MaskUtil;
import com.clawpet.util.PasswordPolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 认证控制器 - 登录/注册/验证码/密码管理/密保问题
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final int MAX_LOGIN_FAILURES = 10;
    private static final int MAX_SECURITY_ANSWER_FAILURES = 10;
    private static final long FAILURE_WINDOW_SECONDS = 900;
    private static final long WS_TICKET_TTL_SECONDS = 60;

    private final AuthService authService;
    private final StringRedisTemplate redisTemplate;
    private final SmsService smsService;
    private final AuditService auditService;

    public AuthController(AuthService authService, StringRedisTemplate redisTemplate,
                          SmsService smsService, AuditService auditService) {
        this.authService = authService;
        this.redisTemplate = redisTemplate;
        this.smsService = smsService;
        this.auditService = auditService;
    }

    /** 获取算术验证码（Base64 图片） */
    @GetMapping("/captcha")
    public Result<Map<String, String>> captcha() {
        CaptchaUtil.CaptchaResult cap = CaptchaUtil.generate();
        String key = UUID.randomUUID().toString().replace("-", "");
        // 5 分钟过期
        redisTemplate.opsForValue().set("captcha:" + key, cap.getAnswer(), 5, TimeUnit.MINUTES);
        return Result.success(Map.of(
                "captchaKey", key,
                "captchaImage", "data:image/jpeg;base64," + cap.getImageBase64()
        ));
    }

    /** 用户登录，校验验证码后返回 JWT 令牌 */
    @PostMapping("/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        String failureKey = loginFailureKey(request.getUsername(), servletRequest.getRemoteAddr());
        checkFailureLimit(failureKey, "登录失败次数过多，请 15 分钟后再试");
        validateCaptcha(request.getCaptchaKey(), request.getCaptchaCode());
        String ip = AuditServiceImpl.clientIp(servletRequest);
        String ua = servletRequest.getHeader("User-Agent");
        try {
            LoginResponse response = authService.login(request);
            redisTemplate.delete(failureKey);
            auditService.logLogin(response.getUser().getId(), request.getUsername(), ip, ua, true, null);
            return Result.success(response);
        } catch (RuntimeException e) {
            recordFailure(failureKey);
            auditService.logLogin(null, request.getUsername(), ip, ua, false, e.getMessage());
            throw e;
        }
    }

    /** 发送手机验证码（开发模式在响应中返回 devCode 供演示/测试） */
    @PostMapping("/sms-code")
    public Result<Map<String, Object>> sendSmsCode(@RequestBody Map<String, String> body) {
        String phone = body == null ? null : body.get("phone");
        String scene = body == null ? null : body.get("scene");
        String devCode = smsService.sendCode(phone, scene);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("expiresIn", 300);
        if (devCode != null) data.put("devCode", devCode);
        return Result.success("验证码已发送", data);
    }

    /** 手机验证码登录 */
    @PostMapping("/phone-login")
    public Result<LoginResponse> phoneLogin(@RequestBody Map<String, String> body, HttpServletRequest servletRequest) {
        String phone = body == null ? null : body.get("phone");
        String code = body == null ? null : body.get("code");
        String ip = AuditServiceImpl.clientIp(servletRequest);
        String ua = servletRequest.getHeader("User-Agent");
        try {
            smsService.verifyCode(phone, "login", code);
            LoginResponse response = authService.phoneLogin(phone);
            auditService.logLogin(response.getUser().getId(), phone, ip, ua, true, "SMS");
            return Result.success(response);
        } catch (RuntimeException e) {
            auditService.logLogin(null, phone, ip, ua, false, e.getMessage());
            throw e;
        }
    }

    /** 手机验证码注册并自动登录 */
    @PostMapping("/phone-register")
    public Result<LoginResponse> phoneRegister(@RequestBody Map<String, String> body, HttpServletRequest servletRequest) {
        String phone = body == null ? null : body.get("phone");
        String code = body == null ? null : body.get("code");
        String nickname = body == null ? null : body.get("nickname");
        String ip = AuditServiceImpl.clientIp(servletRequest);
        String ua = servletRequest.getHeader("User-Agent");
        try {
            smsService.verifyCode(phone, "register", code);
            LoginResponse response = authService.phoneRegister(phone, nickname);
            auditService.logLogin(response.getUser().getId(), phone, ip, ua, true, "SMS_REGISTER");
            return Result.success("注册成功", response);
        } catch (RuntimeException e) {
            auditService.logLogin(null, phone, ip, ua, false, e.getMessage());
            throw e;
        }
    }

    /** 已登录用户绑定/更换手机号 */
    @PostMapping("/phone-bind")
    public Result<Void> bindPhone(Authentication authentication, @RequestBody Map<String, String> body) {
        Long userId = (Long) authentication.getPrincipal();
        String phone = body == null ? null : body.get("phone");
        String code = body == null ? null : body.get("code");
        smsService.verifyCode(phone, "bind", code);
        authService.bindPhone(userId, phone);
        auditService.record("BIND_PHONE", "USER", userId, null, Map.of("phone", MaskUtil.maskPhone(phone)));
        return Result.success("手机号绑定成功", null);
    }

    /** 用户注册，校验验证码后创建账号 */
    @PostMapping("/register")
    public Result<Void> register(@Valid @RequestBody LoginRequest request) {
        validateCaptcha(request.getCaptchaKey(), request.getCaptchaCode());
        authService.register(request);
        return Result.success("注册成功", null);
    }

    /**
     * 校验验证码，失败抛异常
     */
    private void validateCaptcha(String key, String code) {
        if (key == null || code == null || key.isBlank() || code.isBlank()) {
            throw new IllegalArgumentException("验证码不能为空");
        }
        String redisKey = "captcha:" + key;
        String correct = redisTemplate.opsForValue().getAndDelete(redisKey);
        if (correct == null) {
            throw new IllegalArgumentException("验证码已过期，请刷新");
        }
        if (!correct.equals(code.trim())) {
            throw new IllegalArgumentException("验证码错误");
        }
    }

    /** 获取当前登录用户信息 */
    @GetMapping("/me")
    public Result<User> getCurrentUser(Authentication authentication) {
        if (authentication == null || authentication.getPrincipal() == null) {
            return Result.success(null);
        }
        Long userId = (Long) authentication.getPrincipal();
        User user = authService.getCurrentUser(userId);
        return Result.success(user);
    }

    /** 退出登录（前端清除 token 即可） */
    @PostMapping("/logout")
    public Result<Void> logout() {
        return Result.success();
    }

    /**
     * 生成一次性 WebSocket 连接票据（60 秒有效），避免把登录 token 放进 URL。
     */
    @PostMapping("/ws-ticket")
    public Result<Map<String, Object>> createWsTicket(Authentication authentication) {
        if (authentication == null || authentication.getPrincipal() == null) {
            throw BusinessException.unauthorized("请先登录");
        }
        Long userId = (Long) authentication.getPrincipal();
        String ticket = UUID.randomUUID().toString().replace("-", "");
        redisTemplate.opsForValue().set("ws:ticket:" + ticket, String.valueOf(userId),
                WS_TICKET_TTL_SECONDS, TimeUnit.SECONDS);
        return Result.success(Map.of("ticket", ticket, "expiresIn", WS_TICKET_TTL_SECONDS));
    }

    /** 已登录用户修改密码（只能改自己的，必须校验旧密码） */
    @PostMapping("/change-password")
    public Result<Void> changePassword(Authentication authentication, @RequestBody Map<String, String> body) {
        Long userId = (Long) authentication.getPrincipal();
        String newPassword = body.get("newPassword");
        String oldPassword = body.get("oldPassword");
        PasswordPolicy.validate(newPassword);
        if (oldPassword == null || oldPassword.isEmpty()) {
            throw new IllegalArgumentException("请输入当前密码");
        }
        authService.changePassword(userId, oldPassword, newPassword);
        return Result.<Void>success();
    }

    /** 验证当前登录用户密码（敏感操作前用） */
    @PostMapping("/verify-password")
    public Result<Void> verifyPassword(Authentication authentication, @RequestBody Map<String, String> body) {
        Long userId = (Long) authentication.getPrincipal();
        String password = body.get("password");
        if (password == null || password.isEmpty()) return Result.error(400, "密码不能为空");
        boolean ok = authService.verifyPassword(userId, password);
        if (!ok) return Result.error(401, "密码错误");
        return Result.success();
    }

    // ======== 多密保问题 & 忘记密码 ========

    /** 添加一个密保问题（登录后，参数放请求体避免进 URL/日志） */
    @PostMapping("/security-question")
    public Result<Void> addSecurityQuestion(
            Authentication authentication,
            @RequestBody Map<String, String> body) {
        Long userId = (Long) authentication.getPrincipal();
        authService.addSecurityQuestion(userId, body.get("question"), body.get("answer"));
        return Result.success("添加成功", null);
    }

    /** 删除一个密保问题（登录后） */
    @DeleteMapping("/security-question/{id}")
    public Result<Void> deleteSecurityQuestion(
            Authentication authentication,
            @PathVariable Long id) {
        Long userId = (Long) authentication.getPrincipal();
        authService.deleteSecurityQuestion(userId, id);
        return Result.success("删除成功", null);
    }

    /** 获取密保问题列表（忘记密码第一步；不存在的用户返回空列表，避免枚举） */
    @GetMapping("/forgot-password")
    public Result<List<String>> getSecurityQuestions(@RequestParam String username) {
        List<String> questions = authService.getSecurityQuestions(username);
        return Result.success(questions);
    }

    /** 选一个问题验证答案（忘记密码第二步；参数放请求体） */
    @PostMapping("/verify-answer")
    public Result<String> verifyAnswer(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String answer = body.get("answer");
        Long questionId;
        try {
            questionId = Long.valueOf(body.get("questionId"));
        } catch (Exception e) {
            throw new IllegalArgumentException("密保问题或答案错误");
        }
        String failureKey = "security:fail:" + (username == null ? "" : username);
        checkFailureLimit(failureKey, "密保验证失败次数过多，请 15 分钟后再试");
        try {
            String token = authService.verifySecurityAnswer(username, questionId, answer);
            redisTemplate.delete(failureKey);
            return Result.success(token);
        } catch (RuntimeException e) {
            recordFailure(failureKey);
            throw e;
        }
    }

    /** 使用重置 token 设置新密码（忘记密码第三步；token 放请求体，不拼 URL） */
    @PostMapping("/reset-password")
    public Result<Void> resetPassword(@RequestBody Map<String, String> body) {
        authService.resetPassword(body.get("token"), body.get("newPassword"));
        return Result.success("密码重置成功", null);
    }

    private String loginFailureKey(String username, String ip) {
        return "login:fail:" + (ip == null ? "unknown" : ip) + ":" + (username == null ? "" : username);
    }

    private void checkFailureLimit(String key, String message) {
        String count = redisTemplate.opsForValue().get(key);
        if (count != null) {
            try {
                if (Integer.parseInt(count) >= MAX_LOGIN_FAILURES) {
                    throw new IllegalArgumentException(message);
                }
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private void recordFailure(String key) {
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1) {
            redisTemplate.expire(key, FAILURE_WINDOW_SECONDS, TimeUnit.SECONDS);
        }
    }
}
