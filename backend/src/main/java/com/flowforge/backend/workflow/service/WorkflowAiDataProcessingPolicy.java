package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.config.WorkflowAiDataProcessingProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class WorkflowAiDataProcessingPolicy {

    private static final Set<String> SENSITIVE_FIELD_TOKENS = Set.of(
            "password", "passphrase", "secret", "token", "apikey", "authorization", "cookie", "credential",
            "email", "phone", "mobile", "address", "postalcode", "zipcode", "ssn", "socialsecurity",
            "creditcard", "cardnumber", "bankaccount", "routingnumber", "firstname", "lastname", "fullname",
            "displayname", "dateofbirth", "birthdate");
    private static final Set<String> INTERNAL_IDENTIFIER_FIELDS = Set.of(
            "tenantid", "workflowid", "workflowversionid", "workflowstepid", "stepid", "userid", "membershipid",
            "createdbymembershipid");
    private static final Set<String> SENSITIVE_FIELD_PATHS = Set.of("configurationvalue", "conditionvalue");
    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile(
            "(?i)\\b([A-Z0-9_-]*(?:PASSWORD|PASS(?:[_-]?PHRASE)?|SECRET|TOKEN|API[_-]?KEY|ACCESS[_-]?KEY|"
                    + "PRIVATE[_-]?KEY|AUTHORIZATION|COOKIE|CREDENTIAL)[A-Z0-9_-]*)\\b"
                    + "(\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[^\\s,;]+)");
    private static final Pattern BEARER_CREDENTIAL = Pattern.compile("(?i)\\bBearer\\s+[^\\s,;]+");
    private static final Pattern EMAIL = Pattern.compile(
            "(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b");
    private static final Pattern PHONE_NUMBER = Pattern.compile("(?<!\\w)\\+?\\d[\\d(). -]{7,}\\d(?!\\w)");
    private static final Pattern SOCIAL_SECURITY_NUMBER = Pattern.compile("(?<!\\d)\\d{3}[- ]?\\d{2}[- ]?\\d{4}(?!\\d)");
    private static final Pattern PAYMENT_CARD_NUMBER = Pattern.compile("(?<!\\d)(?:\\d[ -]?){13,19}(?!\\d)");
    private static final Pattern COMMON_API_KEY = Pattern.compile(
            "(?i)\\b(?:sk-[A-Za-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{20,}|"
                    + "gh[pousr]_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,}|"
                    + "glpat-[A-Za-z0-9_-]{20,}|xox[baprs]-[A-Za-z0-9-]{10,}|"
                    + "(?:sk|rk)_(?:live|test)_[A-Za-z0-9]{16,}|"
                    + "(?:AKIA|ASIA|AIDA|AROA|AIPA|ANPA|ANVA|ASCA)[A-Z0-9]{16})\\b");
    private static final Pattern JSON_WEB_TOKEN = Pattern.compile(
            "\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\b");
    private static final Pattern PRIVATE_KEY = Pattern.compile(
            "-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----[\\s\\S]*?-----END "
                    + "(?:RSA |EC |OPENSSH )?PRIVATE KEY-----");
    private static final Pattern URL_QUERY = Pattern.compile("(?i)(https?://[^?\\s]+)\\?[^\\s]+");

    private final WorkflowAiDataProcessingProperties properties;
    private final ObjectMapper objectMapper;
    private final Set<String> additionalExcludedFields;

    public WorkflowAiDataProcessingPolicy(WorkflowAiDataProcessingProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.additionalExcludedFields = properties.getAdditionalExcludedFields().stream()
                .map(WorkflowAiDataProcessingPolicy::normalizeField).filter(field -> !field.isBlank()).collect(
                        java.util.stream.Collectors.toUnmodifiableSet());
    }

    public void requireExternalProcessingEnabled() {
        if (!properties.isEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_DATA_PROCESSING_DISABLED",
                    "External AI processing is disabled by the configured data-processing policy.");
        }
    }

    public String sanitizeText(String value) {
        if (value == null) {
            return null;
        }
        String sanitized = BEARER_CREDENTIAL.matcher(value).replaceAll("Bearer [REDACTED]");
        sanitized = SECRET_ASSIGNMENT.matcher(sanitized).replaceAll("$1$2[REDACTED]");
        sanitized = PRIVATE_KEY.matcher(sanitized).replaceAll("[REDACTED_PRIVATE_KEY]");
        sanitized = COMMON_API_KEY.matcher(sanitized).replaceAll("[REDACTED_SECRET]");
        sanitized = JSON_WEB_TOKEN.matcher(sanitized).replaceAll("[REDACTED_TOKEN]");
        sanitized = URL_QUERY.matcher(sanitized).replaceAll("$1?[REDACTED]");
        sanitized = EMAIL.matcher(sanitized).replaceAll("[REDACTED_EMAIL]");
        sanitized = PHONE_NUMBER.matcher(sanitized).replaceAll("[REDACTED_PHONE]");
        sanitized = SOCIAL_SECURITY_NUMBER.matcher(sanitized).replaceAll("[REDACTED_SSN]");
        return PAYMENT_CARD_NUMBER.matcher(sanitized).replaceAll("[REDACTED_CARD]");
    }

    public Map<String, Object> filterContext(Map<String, Object> context) {
        if (context == null || context.isEmpty()) {
            return Map.of();
        }
        try {
            Object normalized = objectMapper.readValue(objectMapper.writeValueAsBytes(context), Object.class);
            if (!(normalized instanceof Map<?, ?> map)) {
                throw invalidContext();
            }
            Object sanitized = sanitizeValue(map, "");
            if (!(sanitized instanceof Map<?, ?> result)) {
                throw invalidContext();
            }
            Map<String, Object> filtered = new LinkedHashMap<>();
            result.forEach((key, value) -> {
                if (key instanceof String field) {
                    filtered.put(field, value);
                }
            });
            return filtered;
        } catch (ApiException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw invalidContext();
        }
    }

    private Object sanitizeValue(Object value, String parentPath) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sanitized = new LinkedHashMap<>();
            map.forEach((rawField, rawValue) -> {
                if (!(rawField instanceof String field)) {
                    return;
                }
                String path = parentPath.isEmpty() ? field : parentPath + "." + field;
                if (!isExcludedField(field, path)) {
                    sanitized.put(field, sanitizeValue(rawValue, path));
                }
            });
            return sanitized;
        }
        if (value instanceof List<?> list) {
            List<Object> sanitized = new ArrayList<>(list.size());
            list.forEach(item -> sanitized.add(sanitizeValue(item, parentPath)));
            return sanitized;
        }
        if (value instanceof String text) {
            return sanitizeText(text);
        }
        return value;
    }

    private boolean isExcludedField(String field, String path) {
        String normalizedField = normalizeField(field);
        String normalizedPath = normalizeField(path);
        return INTERNAL_IDENTIFIER_FIELDS.contains(normalizedField)
                || SENSITIVE_FIELD_TOKENS.stream().anyMatch(normalizedField::contains)
                || SENSITIVE_FIELD_PATHS.stream().anyMatch(normalizedPath::endsWith)
                || additionalExcludedFields.contains(normalizedField)
                || additionalExcludedFields.contains(normalizedPath);
    }

    private static String normalizeField(String field) {
        return field == null ? "" : field.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static ApiException invalidContext() {
        return new ApiException(HttpStatus.BAD_GATEWAY, "AI_CONTEXT_INVALID",
                "The workflow context could not be prepared for external AI processing.");
    }
}
