package com.clawpet.config;

import com.clawpet.security.JwtAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

/**
 * Spring Security 配置 - 定义安全过滤链、CORS 策略、密码编码器
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Value("${app.cors.allowed-origins:http://localhost:3001,http://127.0.0.1:3001}")
    private String allowedOrigins;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    /**
     * 配置安全过滤链：放行公开接口，其余请求需认证，无状态会话 + JWT 过滤器
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // 认证模块里这些接口必须登录后才能调用（其余 /api/auth/** 才是公开的）
                        .requestMatchers("/api/auth/change-password", "/api/auth/verify-password",
                                "/api/auth/security-question", "/api/auth/security-question/**",
                                "/api/auth/ws-ticket", "/api/auth/phone-bind").authenticated()
                        .requestMatchers("/api/auth/**", "/api/public/**").permitAll()
                        .requestMatchers("/api/pet/list", "/api/pet/{id:[0-9]+}").permitAll()
                        .requestMatchers("/api/category/list").permitAll()
                        .requestMatchers("/api/stats/home").permitAll()
                        .requestMatchers("/api/comment/list/**").permitAll()
                        .requestMatchers("/api/photo/**").permitAll()
                        .requestMatchers("/api/shelter").permitAll()
                        .requestMatchers("/api/adoption-story/list").permitAll()
                        .requestMatchers("/api/guide").permitAll()
                        .requestMatchers("/api/agreement/template").permitAll()
                        .requestMatchers("/api/tip/list", "/api/tip/{id:[0-9]+}").permitAll()
                        .requestMatchers("/profile/**").permitAll()
                        .requestMatchers("/ws/**").permitAll()
                        // 接口文档（prod profile 通过配置关闭）
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        // 健康检查/信息/指标：健康与 Prometheus 抓取放行，其余 actuator 需管理员
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info",
                                "/actuator/prometheus").permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        // 注意：/api/upload/** 曾经是 permitAll（匿名可传），现已收紧 —— 它不在
                        // 上面的放行名单里，会掉到这里的 authenticated()，即「必须登录」。
                        // 前端 4 个上传点本来就都带着 Authorization 头，所以无需改动前端。
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * CORS 配置 - 允许来源由 app.cors.allowed-origins 配置（生产只填正式域名）
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        configuration.setAllowedOrigins(origins.isEmpty() ? List.of("http://localhost:3001") : origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    /**
     * BCrypt 密码编码器
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 认证管理器，用于登录认证
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
