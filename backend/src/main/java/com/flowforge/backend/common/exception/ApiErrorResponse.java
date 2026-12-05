package com.flowforge.backend.common.exception;

import java.util.List;

public record ApiErrorResponse(
        int status,
        String code,
        String detail,
        String instance,
        String correlationId,
        List<FieldError> fieldErrors
) {
    public record FieldError(String field, String code, String message) {
    }
}
