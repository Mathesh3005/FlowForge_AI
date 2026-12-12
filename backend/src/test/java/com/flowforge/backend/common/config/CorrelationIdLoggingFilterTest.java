package com.flowforge.backend.common.config;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorrelationIdLoggingFilterTest {

    private final CorrelationIdLoggingFilter filter = new CorrelationIdLoggingFilter();

    @Test
    void validCorrelationIdIsPropagatedAndRemovedFromThreadContext() throws ServletException, IOException {
        String correlationId = UUID.randomUUID().toString();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Correlation-ID", correlationId);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(correlationId, response.getHeader("X-Correlation-ID"));
        assertEquals(correlationId, ((jakarta.servlet.http.HttpServletRequest) chain.getRequest())
                .getHeader("X-Correlation-ID"));
        assertNull(MDC.get("correlation_id"));
    }

    @Test
    void malformedCorrelationIdIsReplacedWithGeneratedUuid() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Correlation-ID", "not-a-uuid");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertTrue(response.getHeader("X-Correlation-ID").matches(
                "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
        assertEquals("not-a-uuid", ((jakarta.servlet.http.HttpServletRequest) chain.getRequest())
                .getHeader("X-Correlation-ID"));
    }
}
