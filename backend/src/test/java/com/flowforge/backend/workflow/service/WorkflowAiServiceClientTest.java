package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.config.WorkflowAiProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowAiServiceClientTest {

    private static final String CORRELATION_ID = "6b53d278-1ac1-4f4d-b132-0582fccd8cd9";

    private final AtomicInteger requestCount = new AtomicInteger();
    private HttpServer server;
    private int responseStatus = 200;
    private byte[] responseBody = "{}".getBytes(StandardCharsets.UTF_8);
    private boolean chunkedResponse;
    private long responseDelayMs;
    private String authorizationHeader;
    private String correlationHeader;
    private String cookieHeader;
    private String requestBody;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/workflows/generate", exchange -> {
            requestCount.incrementAndGet();
            authorizationHeader = exchange.getRequestHeaders().getFirst("Authorization");
            correlationHeader = exchange.getRequestHeaders().getFirst("X-Correlation-ID");
            cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
            requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (responseDelayMs > 0) {
                try {
                    Thread.sleep(responseDelayMs);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus, chunkedResponse ? 0 : responseBody.length);
            exchange.getResponseBody().write(responseBody);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void forwardsOnlyAuthorizedGenerationDataAndCorrelation() {
        WorkflowAiServiceClient client = client(properties());

        assertEquals("{}", client.generate("synthetic prompt", "MANAGER", CORRELATION_ID));

        assertEquals(1, requestCount.get());
        assertEquals("Bearer " + "s".repeat(32), authorizationHeader);
        assertEquals(CORRELATION_ID, correlationHeader);
        assertTrue(requestBody.contains("\"prompt\":\"synthetic prompt\""));
        assertTrue(requestBody.contains("\"approvalRoleCode\":\"MANAGER\""));
        assertFalse(requestBody.contains("tenantId"));
        assertEquals(null, cookieHeader);
    }

    @Test
    void mapsQuotaErrorsWithoutExposingProviderBodiesOrRetrying() {
        responseStatus = 429;
        responseBody = "private provider quota details".getBytes(StandardCharsets.UTF_8);

        ApiException exception = assertThrows(ApiException.class,
                () -> client(properties()).generate("synthetic prompt", null, CORRELATION_ID));

        assertEquals(429, exception.getStatus().value());
        assertFalse(exception.getMessage().contains("private provider quota details"));
        assertEquals(1, requestCount.get());
    }

    @Test
    void mapsServiceAuthenticationFailuresToSanitizedUnavailable() {
        responseStatus = 401;
        responseBody = "shared secret rejected".getBytes(StandardCharsets.UTF_8);

        ApiException exception = assertThrows(ApiException.class,
                () -> client(properties()).generate("synthetic prompt", null, CORRELATION_ID));

        assertEquals(503, exception.getStatus().value());
        assertFalse(exception.getMessage().contains("shared secret"));
    }

    @Test
    void mapsReadTimeoutsAndDoesNotRetry() {
        responseDelayMs = 250;
        WorkflowAiProperties properties = properties();
        properties.setReadTimeoutMs(40);

        ApiException exception = assertThrows(ApiException.class,
                () -> client(properties).generate("synthetic prompt", null, CORRELATION_ID));

        assertEquals(504, exception.getStatus().value());
        assertEquals(1, requestCount.get());
    }

    @Test
    void boundsChunkedResponsesWithoutContentLength() {
        chunkedResponse = true;
        responseBody = "x".repeat(100).getBytes(StandardCharsets.UTF_8);
        WorkflowAiProperties properties = properties();
        properties.setMaxResponseBytes(16);

        ApiException exception = assertThrows(ApiException.class,
                () -> client(properties).generate("synthetic prompt", null, CORRELATION_ID));

        assertEquals(502, exception.getStatus().value());
        assertEquals("AI_RESPONSE_TOO_LARGE", exception.getCode());
    }

    @Test
    void missingServiceConfigurationReturnsSanitized503() {
        WorkflowAiProperties properties = new WorkflowAiProperties();

        ApiException exception = assertThrows(ApiException.class,
                () -> client(properties).generate("synthetic prompt", null, CORRELATION_ID));

        assertEquals(503, exception.getStatus().value());
        assertEquals("AI_SERVICE_NOT_CONFIGURED", exception.getCode());
        assertEquals(0, requestCount.get());
    }

    @Test
    void placeholderServiceSecretIsTreatedAsMissingConfiguration() {
        WorkflowAiProperties properties = properties();
        properties.setSharedSecret("replace-with-a-long-placeholder-secret-value");

        ApiException exception = assertThrows(ApiException.class,
                () -> client(properties).generate("synthetic prompt", null, CORRELATION_ID));

        assertEquals(503, exception.getStatus().value());
        assertEquals(0, requestCount.get());
    }

    @Test
    void invalidServiceUrlIsTreatedAsMissingConfiguration() {
        WorkflowAiProperties properties = properties();
        properties.setBaseUrl("not-a-url");

        ApiException exception = assertThrows(ApiException.class,
                () -> client(properties).generate("synthetic prompt", null, CORRELATION_ID));

        assertEquals(503, exception.getStatus().value());
        assertEquals(0, requestCount.get());
    }

    private WorkflowAiServiceClient client(WorkflowAiProperties properties) {
        return new WorkflowAiServiceClient(properties);
    }

    private WorkflowAiProperties properties() {
        WorkflowAiProperties properties = new WorkflowAiProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setSharedSecret("s".repeat(32));
        return properties;
    }
}
