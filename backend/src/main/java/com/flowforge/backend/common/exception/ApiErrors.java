package com.flowforge.backend.common.exception;

import com.flowforge.backend.common.CorrelationIds;
import jakarta.servlet.http.HttpServletRequest;

import java.util.List;
import java.util.UUID;

public final class ApiErrors {

    public static final String CORRELATION_ID_ATTRIBUTE = "flowforge.correlationId";

    private ApiErrors() {
    }

    public static ApiErrorResponse create(
            HttpServletRequest request,
            int status,
            String code,
            String detail,
            List<ApiErrorResponse.FieldError> fieldErrors
    ) {
        return new ApiErrorResponse(
                status,
                code,
                detail,
                request.getRequestURI(),
                correlationId(request),
                fieldErrors
        );
    }

    private static String correlationId(HttpServletRequest request) {
        Object attribute = request.getAttribute(CORRELATION_ID_ATTRIBUTE);
        String correlationId = attribute instanceof String value ? CorrelationIds.normalizeIfValid(value) : null;
        if (correlationId == null) {
            correlationId = CorrelationIds.normalizeIfValid(request.getHeader("X-Correlation-ID"));
        }
        return correlationId == null ? UUID.randomUUID().toString() : correlationId;
    }
}
