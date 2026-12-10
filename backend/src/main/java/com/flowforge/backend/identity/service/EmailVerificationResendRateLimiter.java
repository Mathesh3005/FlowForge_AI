package com.flowforge.backend.identity.service;

import com.flowforge.backend.identity.config.EmailVerificationProperties;
import com.flowforge.backend.identity.config.LoginThrottleProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class EmailVerificationResendRateLimiter {

    private static final String UPSERT_BUCKET = """
            INSERT INTO email_verification_resend_buckets
                (bucket_hash, scope_type, request_count, window_started_at, next_allowed_at, updated_at)
            VALUES (?, ?, 1, CURRENT_TIMESTAMP,
                    CURRENT_TIMESTAMP + (? * INTERVAL '1 second'), CURRENT_TIMESTAMP)
            ON CONFLICT (bucket_hash) DO UPDATE SET
                request_count = CASE
                    WHEN email_verification_resend_buckets.window_started_at
                         <= CURRENT_TIMESTAMP - (? * INTERVAL '1 second') THEN 1
                    ELSE email_verification_resend_buckets.request_count + 1
                END,
                window_started_at = CASE
                    WHEN email_verification_resend_buckets.window_started_at
                         <= CURRENT_TIMESTAMP - (? * INTERVAL '1 second') THEN CURRENT_TIMESTAMP
                    ELSE email_verification_resend_buckets.window_started_at
                END,
                next_allowed_at = CURRENT_TIMESTAMP + (? * INTERVAL '1 second'),
                updated_at = CURRENT_TIMESTAMP
            WHERE email_verification_resend_buckets.window_started_at
                      <= CURRENT_TIMESTAMP - (? * INTERVAL '1 second')
               OR email_verification_resend_buckets.next_allowed_at <= CURRENT_TIMESTAMP
            RETURNING request_count
            """;

    private final JdbcTemplate jdbcTemplate;
    private final EmailVerificationProperties emailProperties;
    private final LoginThrottleProperties loginProperties;

    public EmailVerificationResendRateLimiter(JdbcTemplate jdbcTemplate,
                                              EmailVerificationProperties emailProperties,
                                              LoginThrottleProperties loginProperties) {
        this.jdbcTemplate = jdbcTemplate;
        this.emailProperties = emailProperties;
        this.loginProperties = loginProperties;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryAcquire(UUID userId, String remoteAddress) {
        int windowSeconds = (int) emailProperties.getResendWindow().toSeconds();
        boolean accountAllowed = userId == null || tryAcquireBucket("ACCOUNT", "account:" + userId,
                emailProperties.getAccountResendLimit(), windowSeconds,
                (int) emailProperties.getResendCooldown().toSeconds());
        boolean sourceAllowed = tryAcquireBucket("SOURCE", "source:" + normalizeAddress(remoteAddress),
                emailProperties.getSourceResendLimit(), windowSeconds, 0);
        return accountAllowed && sourceAllowed;
    }

    private boolean tryAcquireBucket(String scope, String key, int limit, int windowSeconds, int cooldownSeconds) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(UPSERT_BUCKET,
                digest(scope + "\u0000" + key), scope, cooldownSeconds, windowSeconds, windowSeconds,
                cooldownSeconds, windowSeconds);
        if (rows.isEmpty()) {
            return false;
        }
        return ((Number) rows.getFirst().get("request_count")).intValue() <= limit;
    }

    private String normalizeAddress(String remoteAddress) {
        if (remoteAddress == null || remoteAddress.isBlank()) {
            return "unknown";
        }
        String normalized = remoteAddress.trim();
        return normalized.length() > 64 ? normalized.substring(0, 64) : normalized;
    }

    private String digest(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(loginProperties.getHashSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Verification resend limit could not be calculated.", exception);
        }
    }
}
