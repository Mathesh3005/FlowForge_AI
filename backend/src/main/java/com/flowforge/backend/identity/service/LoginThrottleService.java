package com.flowforge.backend.identity.service;

import com.flowforge.backend.identity.config.LoginThrottleProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class LoginThrottleService {

    private static final String UPSERT_FAILURE = """
            INSERT INTO login_throttle_buckets (bucket_hash, failure_count, window_started_at, updated_at)
            VALUES (?, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON CONFLICT (bucket_hash) DO UPDATE SET
                failure_count = CASE
                    WHEN login_throttle_buckets.window_started_at <= CURRENT_TIMESTAMP - (? * INTERVAL '1 second')
                        THEN 1
                    ELSE login_throttle_buckets.failure_count + 1
                END,
                window_started_at = CASE
                    WHEN login_throttle_buckets.window_started_at <= CURRENT_TIMESTAMP - (? * INTERVAL '1 second')
                        THEN CURRENT_TIMESTAMP
                    ELSE login_throttle_buckets.window_started_at
                END,
                updated_at = CURRENT_TIMESTAMP
            RETURNING failure_count
            """;

    private final JdbcTemplate jdbcTemplate;
    private final LoginThrottleProperties properties;
    private final AtomicLong attemptsSinceCleanup = new AtomicLong();

    public LoginThrottleService(JdbcTemplate jdbcTemplate, LoginThrottleProperties properties) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
    }

    public boolean isBlocked(String email, String remoteAddress) {
        if (!properties.isEnabled()) {
            return false;
        }
        String pairHash = pairHash(email, remoteAddress);
        Boolean blocked = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM login_throttle_buckets
                    WHERE bucket_hash = ? AND blocked_until > CURRENT_TIMESTAMP
                )
                """, Boolean.class, pairHash);
        return Boolean.TRUE.equals(blocked);
    }

    @Transactional
    public boolean isSourceRateLimited(String remoteAddress) {
        if (!properties.isEnabled()) {
            return false;
        }
        Integer requests = jdbcTemplate.queryForObject(UPSERT_FAILURE, Integer.class, addressHash(remoteAddress),
                properties.getFailureWindowSeconds(), properties.getFailureWindowSeconds());
        cleanupOccasionally();
        return requests != null && requests > properties.getAddressRequestThreshold();
    }

    @Transactional
    public void recordFailure(String email, String remoteAddress) {
        if (!properties.isEnabled()) {
            return;
        }
        recordBucketFailure(pairHash(email, remoteAddress), properties.getPairFailureThreshold());
        cleanupOccasionally();
    }

    @Transactional
    public void recordSuccess(String email, String remoteAddress) {
        if (!properties.isEnabled()) {
            return;
        }
        jdbcTemplate.update("DELETE FROM login_throttle_buckets WHERE bucket_hash = ?",
                pairHash(email, remoteAddress));
    }

    private void recordBucketFailure(String bucketHash, int threshold) {
        Integer failures = jdbcTemplate.queryForObject(UPSERT_FAILURE, Integer.class, bucketHash,
                properties.getFailureWindowSeconds(), properties.getFailureWindowSeconds());
        if (failures == null || failures < threshold) {
            jdbcTemplate.update("UPDATE login_throttle_buckets SET blocked_until = NULL WHERE bucket_hash = ?",
                    bucketHash);
            return;
        }

        int exponent = Math.min(failures - threshold, 30);
        long delay = Math.min(properties.getMaximumDelaySeconds(),
                (long) properties.getBaseDelaySeconds() * (1L << exponent));
        jdbcTemplate.update("""
                UPDATE login_throttle_buckets
                SET blocked_until = GREATEST(COALESCE(blocked_until, CURRENT_TIMESTAMP),
                        CURRENT_TIMESTAMP + (? * INTERVAL '1 second'))
                WHERE bucket_hash = ?
                """, delay, bucketHash);
    }

    private void cleanupOccasionally() {
        if (attemptsSinceCleanup.incrementAndGet() % 100 == 0) {
            jdbcTemplate.update("DELETE FROM login_throttle_buckets "
                    + "WHERE updated_at < CURRENT_TIMESTAMP - INTERVAL '1 day'");
        }
    }

    private String pairHash(String email, String remoteAddress) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.length() > 320) {
            normalizedEmail = normalizedEmail.substring(0, 320);
        }
        return digest("PAIR\u0000" + normalizedEmail + "\u0000" + normalizeAddress(remoteAddress));
    }

    private String addressHash(String remoteAddress) {
        return digest("ADDRESS\u0000" + normalizeAddress(remoteAddress));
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
            mac.init(new SecretKeySpec(properties.getHashSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Login throttle digest could not be calculated.", exception);
        }
    }
}
