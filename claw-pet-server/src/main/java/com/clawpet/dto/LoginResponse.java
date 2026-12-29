package com.clawpet.dto;

import lombok.Data;

/**
 * 登录响应 DTO - 返回 JWT 令牌和用户基本信息
 */
@Data
public class LoginResponse {
    /** JWT 认证令牌 */
    private String token;
    /** 登录用户信息 */
    private UserInfo user;

    /**
     * 登录响应中的用户信息：只包含界面渲染所需的最小字段，
     * 手机号/真实姓名/身份证/住址等 PII 不在登录响应中返回，个人资料页通过 /api/auth/me 获取。
     */
    @Data
    public static class UserInfo {
        private Long id;
        private String username;
        private String nickname;
        /** 头像 URL */
        private String avatar;
        /** 实名认证状态：unauth / verified */
        private String authStatus;
        /** 用户角色：user / admin */
        private String role;
    }
}
