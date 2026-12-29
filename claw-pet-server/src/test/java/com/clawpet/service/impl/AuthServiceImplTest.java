package com.clawpet.service.impl;

import com.clawpet.entity.User;
import com.clawpet.entity.UserSecurityQuestion;
import com.clawpet.mapper.UserMapper;
import com.clawpet.mapper.UserSecurityQuestionMapper;
import com.clawpet.security.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private UserSecurityQuestionMapper securityMapper;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;

    private JwtUtil jwtUtil;
    private PasswordEncoder passwordEncoder;
    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil("TestSecretKeyForUnitTest12345678901234567890", 86400000L);
        passwordEncoder = new BCryptPasswordEncoder();
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        authService = new AuthServiceImpl(userMapper, securityMapper, jwtUtil, passwordEncoder, redisTemplate);
    }

    @Test
    void resetPassword_拒绝登录Token() {
        String accessToken = jwtUtil.generateToken(2L, "user", "user");

        assertThatThrownBy(() -> authService.resetPassword(accessToken, "newpass123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("重置链接无效");
        verify(userMapper, never()).updateById(any(User.class));
    }

    @Test
    void resetPassword_重置Token只能使用一次() {
        String resetToken = jwtUtil.generateResetToken(2L, "user", 300_000L);
        String tokenId = jwtUtil.getTokenId(resetToken);
        User user = new User();
        user.setId(2L);
        user.setUsername("user");
        user.setPassword(passwordEncoder.encode("oldpass123"));

        when(valueOps.getAndDelete("reset:token:" + tokenId)).thenReturn("2", (String) null);
        when(userMapper.selectById(2L)).thenReturn(user);

        authService.resetPassword(resetToken, "newpass123");

        assertThat(passwordEncoder.matches("newpass123", user.getPassword())).isTrue();
        verify(userMapper).updateById(user);

        // 第二次使用同一个 token：原子消费后返回 null
        assertThatThrownBy(() -> authService.resetPassword(resetToken, "another123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("已失效");
    }

    @Test
    void changePassword_必须校验旧密码且只改自己() {
        User user = new User();
        user.setId(2L);
        user.setPassword(passwordEncoder.encode("oldpass123"));
        when(userMapper.selectById(2L)).thenReturn(user);

        assertThatThrownBy(() -> authService.changePassword(2L, "", "newpass123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("当前密码");
        assertThatThrownBy(() -> authService.changePassword(2L, "wrongpass", "newpass123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("当前密码错误");
        verify(userMapper, never()).updateById(any(User.class));

        authService.changePassword(2L, "oldpass123", "newpass123");
        assertThat(passwordEncoder.matches("newpass123", user.getPassword())).isTrue();
        verify(userMapper).updateById(user);
    }

    @Test
    void updateProfile_不能通过请求体伪造实名状态() {
        User existing = new User();
        existing.setId(2L);
        when(userMapper.selectById(2L)).thenReturn(existing);

        User req = new User();
        req.setAuthStatus("verified");

        authService.updateProfile(2L, req);

        assertThat(req.getAuthStatus()).isEqualTo("unauth");
        verify(userMapper).updateById(req);
    }

    @Test
    void updateProfile_实名信息齐全时进入待审核状态() {
        User existing = new User();
        existing.setId(2L);
        when(userMapper.selectById(2L)).thenReturn(existing);

        User req = new User();
        req.setRealName("张三");
        req.setIdCard("110101199003078917");

        authService.updateProfile(2L, req);

        assertThat(req.getAuthStatus()).isEqualTo("pending");
    }

    @Test
    void updateProfile_已认证用户仅改昵称时保持认证状态() {
        User existing = new User();
        existing.setId(2L);
        existing.setRealName("张三");
        existing.setIdCard("110101199003078917");
        existing.setAuthStatus("verified");
        when(userMapper.selectById(2L)).thenReturn(existing);

        User req = new User();
        req.setNickname("新昵称");

        authService.updateProfile(2L, req);

        assertThat(req.getAuthStatus()).isEqualTo("verified");
    }

    @Test
    void updateProfile_显式清空实名信息时取消认证() {
        User existing = new User();
        existing.setId(2L);
        existing.setRealName("张三");
        existing.setIdCard("110101199003078917");
        existing.setAuthStatus("verified");
        when(userMapper.selectById(2L)).thenReturn(existing);

        User req = new User();
        req.setRealName("");
        req.setIdCard("");

        authService.updateProfile(2L, req);

        assertThat(req.getAuthStatus()).isEqualTo("unauth");
    }

    @Test
    void verifySecurityAnswer_返回重置Token而不是登录Token() {
        User user = new User();
        user.setId(2L);
        user.setUsername("user");
        user.setRole("user");
        UserSecurityQuestion sq = new UserSecurityQuestion();
        sq.setId(1L);
        sq.setUserId(2L);
        sq.setAnswer(passwordEncoder.encode("myanswer"));

        when(userMapper.selectOne(any())).thenReturn(user);
        when(securityMapper.selectOne(any())).thenReturn(sq);

        String token = authService.verifySecurityAnswer("user", 1L, "myanswer");

        assertThat(jwtUtil.isResetToken(token)).isTrue();
        assertThat(jwtUtil.isAccessToken(token)).isFalse();
        verify(valueOps).set(startsWith("reset:token:"), eq("2"), eq(300_000L), eq(TimeUnit.MILLISECONDS));
    }
}
