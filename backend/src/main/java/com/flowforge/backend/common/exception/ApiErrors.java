package com.flowforge.backend.common.exception;

import jakarta.servlet.http.HttpServletRequest;

import java.util.List;
import java.util.UUID;

public final class ApiErrors {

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
                UUID.randomUUID().toString(),
                fieldErrors
        );
    }
}
