package com.flowforge.backend.workflow.entity;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class WorkflowFailureClassification {

    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;
    private static final Pattern ERROR_CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,99}");
    private static final Pattern SECRET_VALUE = Pattern.compile(
            "(?i)\\b(password|passphrase|secret|token|api[ _-]?key|authorization)\\b(\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[^\\s,;]+)");
    private static final Pattern BEARER_CREDENTIAL = Pattern.compile("(?i)\\bBearer\\s+[^\\s,;]+");
    private static final Pattern EMAIL = Pattern.compile("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b");
    private static final Pattern PHONE_NUMBER = Pattern.compile("(?<!\\w)\\+?\\d[\\d(). -]{7,}\\d(?!\\w)");
    private static final Pattern URL_QUERY = Pattern.compile("(?i)(https?://[^?\\s]+)\\?[^\\s]+");

    private WorkflowFailureClassification() {
    }

    public static WorkflowFailureCategory classify(String errorCode, boolean retryable) {
        if (errorCode == null || errorCode.isBlank()) return WorkflowFailureCategory.UNKNOWN;
        return switch (errorCode.toUpperCase(Locale.ROOT)) {
            case "APPROVAL_REJECTED" -> WorkflowFailureCategory.APPROVAL_REJECTED;
            case "RETRY_EXHAUSTED" -> WorkflowFailureCategory.RETRY_EXHAUSTED;
            case "LEASE_EXPIRED", "STEP_TIMEOUT", "EXECUTION_TIMEOUT" -> WorkflowFailureCategory.TIMEOUT;
            case "APPROVER_NOT_FOUND", "APPROVAL_ROLE_INVALID", "APPROVAL_CONFIGURATION_INVALID",
                    "SELF_APPROVAL_NOT_ALLOWED", "INVALID_EXECUTION_RESULT" -> WorkflowFailureCategory.APPLICATION_ERROR;
            default -> retryable ? WorkflowFailureCategory.INFRASTRUCTURE_ERROR
                    : WorkflowFailureCategory.APPLICATION_ERROR;
        };
    }

    public static WorkflowFailureCategory categoryFromDetails(Map<String, Object> details,
                                                                String errorCode, boolean retryable) {
        Object category = details == null ? null : details.get("failureCategory");
        if (category instanceof String value) {
            try {
                return WorkflowFailureCategory.valueOf(value);
            } catch (IllegalArgumentException ignored) {
                return classify(errorCode, retryable);
            }
        }
        return classify(errorCode, retryable);
    }

    public static String safeErrorCode(String value) {
        if (value == null || !ERROR_CODE.matcher(value).matches()) return "WORKFLOW_STEP_FAILED";
        return value;
    }

    public static String sanitizeMessage(String value) {
        if (value == null || value.isBlank()) return "Step execution failed.";
        String firstLine = value.lines().findFirst().orElse("");
        String sanitized = BEARER_CREDENTIAL.matcher(firstLine).replaceAll("Bearer [REDACTED]");
        sanitized = SECRET_VALUE.matcher(sanitized).replaceAll("$1$2[REDACTED]");
        sanitized = URL_QUERY.matcher(sanitized).replaceAll("$1?[REDACTED]");
        sanitized = EMAIL.matcher(sanitized).replaceAll("[REDACTED_EMAIL]");
        sanitized = PHONE_NUMBER.matcher(sanitized).replaceAll("[REDACTED_PHONE]");
        sanitized = sanitized.replaceAll("[\\p{Cntrl}&&[^\\t]]", " ").trim();
        if (sanitized.isEmpty()) return "Step execution failed.";
        if (sanitized.length() > MAX_ERROR_MESSAGE_LENGTH) {
            return sanitized.substring(0, MAX_ERROR_MESSAGE_LENGTH);
        }
        return sanitized;
    }

    public static String safeText(String value, int maxLength) {
        String sanitized = sanitizeMessage(value);
        return sanitized.length() <= maxLength ? sanitized : sanitized.substring(0, maxLength);
    }

    public static boolean retryableFromDetails(Map<String, Object> details, String errorCode) {
        Object retryable = details == null ? null : details.get("retryable");
        if (retryable instanceof Boolean value) return value;
        return "LEASE_EXPIRED".equals(errorCode);
    }
}
