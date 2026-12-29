package com.clawpet.util;

/** PII 脱敏工具：日志、列表、导出统一使用，避免明文手机号/身份证/姓名泄露 */
public final class MaskUtil {
    private MaskUtil() {}

    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) return "";
        String p = phone.trim();
        if (p.length() < 7) return p.charAt(0) + "****";
        return p.substring(0, 3) + "****" + p.substring(p.length() - 4);
    }

    public static String maskIdCard(String idCard) {
        if (idCard == null || idCard.isBlank()) return "";
        String s = idCard.trim();
        if (s.length() <= 7) return s.charAt(0) + "****";
        return s.substring(0, 3) + "*".repeat(Math.max(4, s.length() - 7)) + s.substring(s.length() - 4);
    }

    public static String maskName(String name) {
        if (name == null || name.isBlank()) return "";
        String s = name.trim();
        if (s.length() == 1) return s + "*";
        return s.charAt(0) + "*".repeat(s.length() - 1);
    }

    public static String maskAddress(String address) {
        if (address == null || address.isBlank()) return "";
        String s = address.trim();
        if (s.length() <= 6) return s.charAt(0) + "****";
        return s.substring(0, 6) + "****";
    }

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) return "";
        int at = email.indexOf('@');
        if (at <= 0) return "****";
        String name = email.substring(0, at);
        String prefix = name.length() <= 1 ? name : name.substring(0, 1);
        return prefix + "****" + email.substring(at);
    }

    public static String maskRecipient(String channel, String recipient) {
        if ("email".equals(channel)) return maskEmail(recipient);
        return maskPhone(recipient);
    }
}
