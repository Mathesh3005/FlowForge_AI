package com.flowforge.backend.common.config;

import com.flowforge.backend.common.CorrelationIds;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class CorrelationIdLoggingFilter extends OncePerRequestFilter {

    private static final String HEADER_NAME = "X-Correlation-ID";
    private static final String MDC_KEY = "correlation_id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String correlationId = CorrelationIds.normalizeIfValid(request.getHeader(HEADER_NAME));
        if (correlationId == null) {
            correlationId = UUID.randomUUID().toString();
        }

        MDC.put(MDC_KEY, correlationId);
        response.setHeader(HEADER_NAME, correlationId);
        try {
            HttpServletRequest correlatedRequest = request.getHeader(HEADER_NAME) != null
                    && CorrelationIds.normalizeIfValid(request.getHeader(HEADER_NAME)) == null
                    ? request : new CorrelationIdRequest(request, correlationId);
            filterChain.doFilter(correlatedRequest, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    private static final class CorrelationIdRequest extends HttpServletRequestWrapper {

        private final String correlationId;

        private CorrelationIdRequest(HttpServletRequest request, String correlationId) {
            super(request);
            this.correlationId = correlationId;
        }

        @Override
        public String getHeader(String name) {
            return HEADER_NAME.equalsIgnoreCase(name) ? correlationId : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            return HEADER_NAME.equalsIgnoreCase(name)
                    ? Collections.enumeration(List.of(correlationId)) : super.getHeaders(name);
        }
    }
}
