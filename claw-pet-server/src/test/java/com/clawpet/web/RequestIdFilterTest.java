package com.clawpet.web;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void 无请求头时生成请求ID并写入响应头与MDC() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/pet/list");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> during = new AtomicReference<>();
        FilterChain chain = (req, res) -> during.set(MDC.get(RequestIdFilter.MDC_KEY));

        filter.doFilterInternal(request, response, chain);

        String header = response.getHeader(RequestIdFilter.HEADER);
        assertThat(header).isNotBlank().matches("[A-Za-z0-9_-]{8,64}");
        assertThat(during.get()).isEqualTo(header);
        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void 透传合法请求ID并替换非法请求ID() throws Exception {
        MockHttpServletRequest validReq = new MockHttpServletRequest("GET", "/api/pet/list");
        validReq.addHeader(RequestIdFilter.HEADER, "trace_12345678");
        MockHttpServletResponse validRes = new MockHttpServletResponse();
        filter.doFilterInternal(validReq, validRes, (req, res) -> {
        });
        assertThat(validRes.getHeader(RequestIdFilter.HEADER)).isEqualTo("trace_12345678");

        MockHttpServletRequest invalidReq = new MockHttpServletRequest("GET", "/api/pet/list");
        invalidReq.addHeader(RequestIdFilter.HEADER, "bad id with spaces!");
        MockHttpServletResponse invalidRes = new MockHttpServletResponse();
        filter.doFilterInternal(invalidReq, invalidRes, (req, res) -> {
        });
        assertThat(invalidRes.getHeader(RequestIdFilter.HEADER))
                .isNotEqualTo("bad id with spaces!")
                .matches("[A-Za-z0-9_-]{8,64}");
    }

    @Test
    void 下游抛异常时仍清理MDC() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/pet/list");
        MockHttpServletResponse response = new MockHttpServletResponse();
        try {
            filter.doFilterInternal(request, response, (req, res) -> {
                throw new IllegalStateException("boom");
            });
        } catch (Exception ignored) {
        }
        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
    }
}
