package com.flowforge.backend.common.exception;

import com.flowforge.backend.identity.exception.IdentityException;
import com.flowforge.backend.workflow.config.WorkflowAiRequestBodySizeLimitFilter.RequestBodyTooLargeException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Comparator;
import java.util.List;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiErrorResponse> handleApiException(
            ApiException exception,
            HttpServletRequest request
    ) {
        return response(request, exception.getStatus(), exception.getCode(), exception.getMessage(),
                exception.getFieldErrors());
    }

    @ExceptionHandler(IdentityException.class)
    public ResponseEntity<ApiErrorResponse> handleIdentityException(
            IdentityException exception,
            HttpServletRequest request
    ) {
        return response(request, exception.getStatus(), exception.getCode(), exception.getMessage(), List.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidationException(
            MethodArgumentNotValidException exception,
            HttpServletRequest request
    ) {
        List<ApiErrorResponse.FieldError> fieldErrors = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(error -> new ApiErrorResponse.FieldError(
                        error.getField(),
                        validationCode(error.getCode()),
                        error.getDefaultMessage() == null ? "Invalid value." : error.getDefaultMessage()
                ))
                .sorted(Comparator.comparing(ApiErrorResponse.FieldError::field))
                .toList();
        return response(
                request,
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "One or more fields are invalid.",
                fieldErrors
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableMessage(
            HttpMessageNotReadableException exception,
            HttpServletRequest request
    ) {
        if (hasCause(exception, RequestBodyTooLargeException.class)) {
            return response(request, HttpStatus.PAYLOAD_TOO_LARGE, "REQUEST_TOO_LARGE",
                    "The request body exceeds the allowed size.", List.of());
        }
        return response(
                request,
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "The request body is invalid.",
                List.of()
        );
    }

    private static boolean hasCause(Throwable throwable, Class<? extends Throwable> expectedType) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (expectedType.isInstance(cause)) {
                return true;
            }
        }
        return false;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception,
            HttpServletRequest request
    ) {
        return response(request, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "One or more request parameters are invalid.", List.of());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthenticationException(
            AuthenticationException exception,
            HttpServletRequest request
    ) {
        return response(
                request,
                HttpStatus.UNAUTHORIZED,
                "INVALID_CREDENTIALS",
                "The email or password is incorrect.",
                List.of()
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(
            AccessDeniedException exception,
            HttpServletRequest request
    ) {
        return response(
                request,
                HttpStatus.FORBIDDEN,
                "FORBIDDEN",
                "You are not allowed to perform this action.",
                List.of()
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalArgument(
            IllegalArgumentException exception,
            HttpServletRequest request
    ) {
        return response(
                request,
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "The request contains invalid values.",
                List.of()
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpectedException(
            Exception exception,
            HttpServletRequest request
    ) {
        logger.error("Unexpected API error for {}", request.getRequestURI(), exception);
        return response(
                request,
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "An unexpected error occurred.",
                List.of()
        );
    }

    private ResponseEntity<ApiErrorResponse> response(
            HttpServletRequest request,
            HttpStatus status,
            String code,
            String detail,
            List<ApiErrorResponse.FieldError> fieldErrors
    ) {
        ApiErrorResponse error = ApiErrors.create(
                request,
                status.value(),
                code,
                detail,
                fieldErrors
        );
        return ResponseEntity.status(status).header("X-Correlation-ID", error.correlationId()).body(error);
    }

    private String validationCode(String constraint) {
        if (constraint == null) {
            return "INVALID";
        }
        return switch (constraint) {
            case "NotBlank" -> "NOT_BLANK";
            case "NotNull" -> "REQUIRED";
            case "Email" -> "INVALID_EMAIL";
            case "Size" -> "INVALID_LENGTH";
            default -> "INVALID";
        };
    }
}
