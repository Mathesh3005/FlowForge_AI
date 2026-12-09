package com.flowforge.backend.workflow;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.integration.PostgresIntegrationTest;
import com.flowforge.backend.workflow.config.AiRequestQuotaProperties;
import com.flowforge.backend.workflow.service.AiRequestQuotaService;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "flowforge.ai-service.quotas.user-requests-per-window=2",
        "flowforge.ai-service.quotas.tenant-requests-per-window=3",
        "flowforge.ai-service.quotas.window-seconds=3600",
        "flowforge.ai-service.quotas.max-concurrent-per-user=1",
        "flowforge.ai-service.quotas.max-concurrent-per-tenant=2"
})
class AiRequestQuotaIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private AiRequestQuotaService quotaService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private AiRequestQuotaProperties properties;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void enforcesPerUserAndPerTenantRequestWindows() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        assertEquals("accepted", quotaService.execute(userId, tenantId, () -> "accepted"));
        assertEquals("accepted", quotaService.execute(userId, tenantId, () -> "accepted"));
        ApiException userLimit = assertThrows(ApiException.class,
                () -> quotaService.execute(userId, tenantId, () -> "not executed"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, userLimit.getStatus());

        UUID tenantQuotaId = UUID.randomUUID();
        for (int request = 0; request < 3; request++) {
            assertEquals("accepted", quotaService.execute(UUID.randomUUID(), tenantQuotaId, () -> "accepted"));
        }
        ApiException tenantLimit = assertThrows(ApiException.class,
                () -> quotaService.execute(UUID.randomUUID(), tenantQuotaId, () -> "not executed"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, tenantLimit.getStatus());
        assertTrue(meterRegistry.find("flowforge.ai.request.admission")
                .tag("outcome", "rejected").counter().count() > 0);
    }

    @Test
    void serializesConcurrentAdmissionsAcrossIndependentServiceInstances() throws Exception {
        AiRequestQuotaService secondInstance = new AiRequestQuotaService(
                jdbcTemplate, transactionTemplate, properties, meterRegistry);
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CountDownLatch requestEntered = new CountDownLatch(1);
        CountDownLatch releaseRequest = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<String> firstRequest = executor.submit(() -> quotaService.execute(userId, tenantId, () -> {
                requestEntered.countDown();
                try {
                    if (!releaseRequest.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to release test request.");
                    }
                    return "completed";
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Test request was interrupted.", exception);
                }
            }));
            assertTrue(requestEntered.await(5, TimeUnit.SECONDS));

            ApiException concurrentLimit = assertThrows(ApiException.class,
                    () -> secondInstance.execute(userId, tenantId, () -> "not executed"));
            assertEquals(HttpStatus.TOO_MANY_REQUESTS, concurrentLimit.getStatus());

            releaseRequest.countDown();
            assertEquals("completed", firstRequest.get(5, TimeUnit.SECONDS));
            assertEquals("released", secondInstance.execute(userId, tenantId, () -> "released"));
        } finally {
            releaseRequest.countDown();
            executor.shutdownNow();
        }
    }
}
