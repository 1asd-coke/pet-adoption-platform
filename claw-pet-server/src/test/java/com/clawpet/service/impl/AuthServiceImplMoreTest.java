package com.clawpet.service.impl;

import com.clawpet.common.BusinessException;
import com.clawpet.dto.LoginRequest;
import com.clawpet.dto.LoginResponse;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplMoreTest {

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

    private User user(long id, String username, String rawPassword) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setNickname("昵称");
        u.setPassword(passwordEncoder.encode(rawPassword));
        u.setRole("user");
        u.setAuthStatus("unauth");
        return u;
    }

    @Test
    void 登录成功签发访问令牌且响应不含PII() throws Exception {
        User u = user(2L, "user", "oldpass123");
        u.setPhone("13800000000");
        u.setRealName("张三");
        u.setIdCard("110101199003078917");
        u.setAddress("上海市静安区某路 1 号");
        when(userMapper.selectOne(any())).thenReturn(u);
        LoginRequest req = new LoginRequest();
        req.setUsername("user");
        req.setPassword("oldpass123");

        LoginResponse resp = authService.login(req);

        assertThat(resp.getToken()).isNotBlank();
        assertThat(jwtUtil.isAccessToken(resp.getToken())).isTrue();
        assertThat(resp.getUser().getUsername()).isEqualTo("user");
        assertThat(resp.getUser().getRole()).isEqualTo("user");
        String json = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(resp);
        assertThat(json).doesNotContain("13800000000", "110101199003078917", "张三", "静安区");
    }

    @Test
    void 登录用户不存在或密码错误统一返回401() {
        when(userMapper.selectOne(any())).thenReturn(null);
        LoginRequest req = new LoginRequest();
        req.setUsername("ghost");
        req.setPassword("oldpass123");
        assertThatThrownBy(() -> authService.login(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户名或密码错误");

        when(userMapper.selectOne(any())).thenReturn(user(2L, "user", "oldpass123"));
        req.setPassword("wrongpass1");
        assertThatThrownBy(() -> authService.login(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户名或密码错误");
    }

    @Test
    void 注册校验密码策略与重名并可同时写入密保问题() {
        LoginRequest req = new LoginRequest();
        req.setUsername("newuser");
        req.setPassword("short");
        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOf(IllegalArgumentException.class);

        req.setPassword("newpass123");
        when(userMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户名已存在");

        when(userMapper.selectCount(any())).thenReturn(0L);
        when(userMapper.insert(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(9L);
            return 1;
        });
        req.setSecurityQuestion("我的小学");
        req.setSecurityAnswer("实验一小");
        authService.register(req);

        verify(securityMapper).insert(any(UserSecurityQuestion.class));
    }

    @Test
    void 当前用户脱敏与不存在时404() {
        User u = user(2L, "user", "oldpass123");
        when(userMapper.selectById(2L)).thenReturn(u);
        assertThat(authService.getCurrentUser(2L).getPassword()).isNull();

        when(userMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> authService.getCurrentUser(99L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户不存在");
    }

    @Test
    void 更新资料用户不存在时报错并支持注销账号() {
        when(userMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> authService.updateProfile(99L, new User()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户不存在");

        authService.deleteAccount(2L);
        verify(userMapper).deleteById(2L);
    }

    @Test
    void 密保问题增删查与防枚举() {
        assertThatThrownBy(() -> authService.addSecurityQuestion(2L, " ", "a"))
                .isInstanceOf(IllegalArgumentException.class);
        when(userMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> authService.addSecurityQuestion(99L, "q", "a"))
                .isInstanceOf(BusinessException.class);

        when(userMapper.selectById(2L)).thenReturn(user(2L, "user", "oldpass123"));
        authService.addSecurityQuestion(2L, "问题", "答案");
        verify(securityMapper).insert(any(UserSecurityQuestion.class));

        when(userMapper.selectOne(any())).thenReturn(null);
        assertThat(authService.getSecurityQuestions("ghost")).isEmpty();

        when(userMapper.selectOne(any())).thenReturn(user(2L, "user", "oldpass123"));
        UserSecurityQuestion sq = new UserSecurityQuestion();
        sq.setId(3L);
        sq.setQuestion("问题");
        when(securityMapper.selectList(any())).thenReturn(List.of(sq));
        assertThat(authService.getSecurityQuestions("user")).containsExactly("3:问题");

        authService.deleteSecurityQuestion(2L, 3L);
        verify(securityMapper).delete(any());
    }

    @Test
    void 密保答案错误或问题不存在统一提示() {
        when(userMapper.selectOne(any())).thenReturn(user(2L, "user", "oldpass123"));
        when(securityMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> authService.verifySecurityAnswer("user", 1L, "x"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("密保问题或答案错误");

        UserSecurityQuestion sq = new UserSecurityQuestion();
        sq.setId(1L);
        sq.setUserId(2L);
        sq.setAnswer(passwordEncoder.encode("right"));
        when(securityMapper.selectOne(any())).thenReturn(sq);
        assertThatThrownBy(() -> authService.verifySecurityAnswer("user", 1L, "wrong"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("密保问题或答案错误");
    }

    @Test
    void 校验密码与重置密码用户不存在分支() {
        User u = user(2L, "user", "oldpass123");
        when(userMapper.selectById(2L)).thenReturn(u);
        assertThat(authService.verifyPassword(2L, "oldpass123")).isTrue();
        assertThat(authService.verifyPassword(2L, "bad")).isFalse();
        when(userMapper.selectById(99L)).thenReturn(null);
        assertThat(authService.verifyPassword(99L, "oldpass123")).isFalse();

        String resetToken = jwtUtil.generateResetToken(99L, "ghost", 300_000L);
        String tokenId = jwtUtil.getTokenId(resetToken);
        when(valueOps.getAndDelete("reset:token:" + tokenId)).thenReturn("99");
        assertThatThrownBy(() -> authService.resetPassword(resetToken, "newpass123"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户不存在");
    }

    @Test
    void 重置令牌校验失败分支() {
        assertThatThrownBy(() -> authService.resetPassword("not-a-token", "newpass123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("重置链接无效");

        String resetToken = jwtUtil.generateResetToken(2L, "user", 300_000L);
        String tokenId = jwtUtil.getTokenId(resetToken);
        when(valueOps.getAndDelete(eq("reset:token:" + tokenId))).thenReturn(null);
        assertThatThrownBy(() -> authService.resetPassword(resetToken, "newpass123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("已失效");
        verify(userMapper, never()).updateById(any(User.class));
    }

    @Test
    void 修改密码时密码策略与用户不存在校验() {
        assertThatThrownBy(() -> authService.changePassword(2L, "oldpass123", "weak"))
                .isInstanceOf(IllegalArgumentException.class);
        when(userMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> authService.changePassword(99L, "oldpass123", "newpass123"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户不存在");
    }
}
