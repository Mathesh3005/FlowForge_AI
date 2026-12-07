package com.flowforge.backend.common.exception;

import org.springframework.http.HttpStatus;

import java.util.List;

public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final List<ApiErrorResponse.FieldError> fieldErrors;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, List.of(), null);
    }

    public ApiException(HttpStatus status, String code, String message, Throwable cause) {
        this(status, code, message, List.of(), cause);
    }

    public ApiException(HttpStatus status, String code, String message,
                        List<ApiErrorResponse.FieldError> fieldErrors) {
        this(status, code, message, fieldErrors, null);
    }

    private ApiException(HttpStatus status, String code, String message,
                         List<ApiErrorResponse.FieldError> fieldErrors, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public List<ApiErrorResponse.FieldError> getFieldErrors() {
        return fieldErrors;
    }
}
