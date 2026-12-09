package com.flowforge.backend.workflow.service;

import com.sun.net.httpserver.HttpServer;
import com.flowforge.backend.workflow.config.WorkflowAiDataProcessingProperties;
import com.flowforge.backend.workflow.config.WorkflowAiProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowAiAssistantServiceClientTest {

    private static final String CORRELATION_ID = "6b53d278-1ac1-4f4d-b132-0582fccd8cd9";

    private HttpServer server;
    private String authorizationHeader;
    private String correlationHeader;
    private String cookieHeader;
    private String requestBody;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/workflows/assistant", exchange -> {
            authorizationHeader = exchange.getRequestHeaders().getFirst("Authorization");
            correlationHeader = exchange.getRequestHeaders().getFirst("X-Correlation-ID");
            cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
            requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void forwardsOnlyAssistantDataAndServiceCredentialsWithCorrelationId() {
        WorkflowAiProperties properties = new WorkflowAiProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setSharedSecret("s".repeat(32));
        WorkflowAiDataProcessingProperties dataProperties = new WorkflowAiDataProcessingProperties();
        dataProperties.setEnabled(true);
        WorkflowAiServiceClient client = new WorkflowAiServiceClient(properties,
                new WorkflowAiDataProcessingPolicy(dataProperties, new ObjectMapper()));

        assertEquals("{}", client.askAssistant("synthetic question", Map.of("steps", java.util.List.of()),
                CORRELATION_ID));

        assertEquals("Bearer " + "s".repeat(32), authorizationHeader);
        assertEquals(CORRELATION_ID, correlationHeader);
        assertTrue(requestBody.contains("\"question\":\"synthetic question\""));
        assertTrue(requestBody.contains("\"workflowContext\""));
        assertFalse(requestBody.contains("tenantId"));
        assertNull(cookieHeader);
    }
}
