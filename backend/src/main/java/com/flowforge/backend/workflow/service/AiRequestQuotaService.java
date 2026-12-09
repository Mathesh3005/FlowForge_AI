package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.config.AiRequestQuotaProperties;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class AiRequestQuotaService {

    private static final String LIMIT_CODE = "AI_REQUEST_LIMIT_EXCEEDED";
    private static final String LIMIT_MESSAGE = "The AI request limit has been reached. Try again later.";

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final AiRequestQuotaProperties properties;
    private final MeterRegistry meterRegistry;

    public AiRequestQuotaService(JdbcTemplate jdbcTemplate, TransactionTemplate transactionTemplate,
                                 AiRequestQuotaProperties properties, MeterRegistry meterRegistry) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
    }

    public <T> T execute(UUID userId, UUID tenantId, Supplier<T> request) {
        Objects.requireNonNull(userId);
        Objects.requireNonNull(tenantId);
        Objects.requireNonNull(request);

        UUID leaseId;
        try {
            leaseId = Objects.requireNonNull(transactionTemplate.execute(status -> reserve(userId, tenantId)));
        } catch (ApiException exception) {
            meterRegistry.counter("flowforge.ai.request.admission", "outcome", "rejected").increment();
            throw exception;
        }

        meterRegistry.counter("flowforge.ai.request.admission", "outcome", "admitted").increment();
        try {
            return request.get();
        } finally {
            transactionTemplate.executeWithoutResult(status -> jdbcTemplate.update(
                    "DELETE FROM ai_request_leases WHERE lease_id = ?", leaseId));
        }
    }

    private UUID reserve(UUID userId, UUID tenantId) {
        jdbcTemplate.update("DELETE FROM ai_request_leases WHERE expires_at <= CURRENT_TIMESTAMP");
        jdbcTemplate.update("DELETE FROM ai_request_quota_counters "
                        + "WHERE window_start < CURRENT_TIMESTAMP - INTERVAL '2 days'");

        lockConcurrencyScopes(userId, tenantId);
        if (countActiveUserLeases(userId) >= properties.getMaxConcurrentPerUser()
                || countActiveTenantLeases(tenantId) >= properties.getMaxConcurrentPerTenant()) {
            throw limitExceeded();
        }

        var windowStart = jdbcTemplate.queryForObject("""
                SELECT to_timestamp(floor(extract(epoch FROM CURRENT_TIMESTAMP) / ?) * ?)
                """, java.sql.Timestamp.class, properties.getWindowSeconds(), properties.getWindowSeconds());
        if (windowStart == null
                || !consumeQuota("USER", userId, windowStart, properties.getUserRequestsPerWindow())
                || !consumeQuota("TENANT", tenantId, windowStart, properties.getTenantRequestsPerWindow())) {
            throw limitExceeded();
        }

        UUID leaseId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO ai_request_leases (lease_id, tenant_id, user_id, expires_at)
                VALUES (?, ?, ?, CURRENT_TIMESTAMP + (? * INTERVAL '1 second'))
                """, leaseId, tenantId, userId, properties.getLeaseSeconds());
        return leaseId;
    }

    private void lockConcurrencyScopes(UUID userId, UUID tenantId) {
        jdbcTemplate.update("""
                INSERT INTO ai_request_concurrency_scopes (scope_type, scope_id)
                VALUES ('TENANT', ?), ('USER', ?)
                ON CONFLICT (scope_type, scope_id) DO NOTHING
                """, tenantId, userId);
        jdbcTemplate.query("""
                SELECT scope_type FROM ai_request_concurrency_scopes
                WHERE (scope_type = 'TENANT' AND scope_id = ?)
                   OR (scope_type = 'USER' AND scope_id = ?)
                ORDER BY scope_type, scope_id
                FOR UPDATE
                """, resultSet -> {
            while (resultSet.next()) {
                resultSet.getString(1);
            }
        }, tenantId, userId);
    }

    private long countActiveUserLeases(UUID userId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM ai_request_leases
                WHERE user_id = ? AND expires_at > CURRENT_TIMESTAMP
                """, Long.class, userId);
        return count == null ? 0 : count;
    }

    private long countActiveTenantLeases(UUID tenantId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM ai_request_leases
                WHERE tenant_id = ? AND expires_at > CURRENT_TIMESTAMP
                """, Long.class, tenantId);
        return count == null ? 0 : count;
    }

    private boolean consumeQuota(String scopeType, UUID scopeId, java.sql.Timestamp windowStart, int limit) {
        List<Integer> updated = jdbcTemplate.queryForList("""
                INSERT INTO ai_request_quota_counters (scope_type, scope_id, window_start, request_count)
                VALUES (?, ?, ?, 1)
                ON CONFLICT (scope_type, scope_id, window_start) DO UPDATE
                    SET request_count = ai_request_quota_counters.request_count + 1
                    WHERE ai_request_quota_counters.request_count < ?
                RETURNING request_count
                """, Integer.class, scopeType, scopeId, windowStart, limit);
        return !updated.isEmpty();
    }

    private static ApiException limitExceeded() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, LIMIT_CODE, LIMIT_MESSAGE);
    }
}
