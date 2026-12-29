package com.clawpet.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordPolicyTest {

    @Test
    void 合法密码通过() {
        assertThatCode(() -> PasswordPolicy.validate("admin123")).doesNotThrowAnyException();
        assertThatCode(() -> PasswordPolicy.validate("Passw0rd!")).doesNotThrowAnyException();
    }

    @Test
    void 过短或缺少字母数字被拒绝() {
        assertThatThrownBy(() -> PasswordPolicy.validate("abc123")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PasswordPolicy.validate("12345678")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PasswordPolicy.validate("abcdefgh")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PasswordPolicy.validate(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
