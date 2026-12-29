package com.clawpet.common;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void 业务异常透传状态码与提示() {
        ResponseEntity<Result<Void>> res = handler.handleBusinessException(BusinessException.conflict("冲突"));
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(res.getBody().getCode()).isEqualTo(409);
        assertThat(res.getBody().getMessage()).isEqualTo("冲突");
    }

    @Test
    void 参数异常与权限异常返回明确状态码() {
        assertThat(handler.handleIllegalArgument(new IllegalArgumentException("参数错误")).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        ResponseEntity<Result<Void>> denied = handler.handleAccessDenied(new AccessDeniedException("no"));
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(denied.getBody().getMessage()).isEqualTo("无权访问");
    }

    @Test
    void 静态资源不存在返回404() {
        ResponseEntity<Result<Void>> res = handler.handleNoResourceFound(
                new NoResourceFoundException(HttpMethod.GET, "/profile/missing.png"));
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(res.getBody().getMessage()).isEqualTo("资源不存在");
    }

    @Test
    void 未预期异常脱敏返回500通用文案() {
        ResponseEntity<Result<Void>> runtime = handler.handleRuntimeException(new RuntimeException("SQL error"));
        assertThat(runtime.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(runtime.getBody().getMessage()).doesNotContain("SQL").contains("服务器内部错误");

        ResponseEntity<Result<Void>> checked = handler.handleException(new Exception("boom"));
        assertThat(checked.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(checked.getBody().getMessage()).doesNotContain("boom");
    }
}
