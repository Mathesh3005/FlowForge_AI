package com.flowforge.backend.workflow;

import com.flowforge.backend.integration.AuthenticatedApiIntegrationTest;
import com.flowforge.backend.workflow.config.WorkflowAiProperties;
import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "flowforge.ai-service.data-processing.enabled=true",
        "flowforge.ai-service.connect-timeout-ms=1000",
        "flowforge.ai-service.read-timeout-ms=700"
})
@AutoConfigureMockMvc
class WorkflowAiServiceHttpIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final String WORKFLOWS = "/api/v1/tenants/{tenantId}/workflows";
    private static final String SERVICE_SECRET = UUID.randomUUID() + "-" + UUID.randomUUID();
    private static final int SERVICE_PORT = availablePort();
    private static Process aiService;

    @Autowired
    private WorkflowAiProperties aiProperties;


    @DynamicPropertySource
    static void configureAiService(DynamicPropertyRegistry registry) {
        startAiService();
        registry.add("flowforge.ai-service.base-url", () -> "http://127.0.0.1:" + SERVICE_PORT);
        registry.add("flowforge.ai-service.shared-secret", () -> SERVICE_SECRET);
    }

    @AfterAll
    static void stopAiService() throws InterruptedException {
        if (aiService != null) {
            aiService.destroy();
            if (!aiService.waitFor(5, TimeUnit.SECONDS)) {
                aiService.destroyForcibly();
                aiService.waitFor(5, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void springBootCallsFastApiOverHttpAndPersistsTheValidatedResponse() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        String correlationId = UUID.randomUUID().toString();

        MvcResult result = generate(owner, tenantId, workflowId,
                "Create a small test workflow.", correlationId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.steps.length()").value(3))
                .andReturn();

        JsonNode generated = objectMapper.readTree(result.getResponse().getContentAsString());
        assertFalse(generated.path("id").asString().isBlank());
        assertEquals(correlationId, result.getResponse().getHeader("X-Correlation-ID"));
    }

    @Test
    void fastApiRejectsAnInvalidInternalServiceCredential() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        aiProperties.setSharedSecret("invalid-integration-credential-not-valid");

        try {
            generate(owner, tenantId, workflowId, "A normal request.", UUID.randomUUID().toString())
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("AI_SERVICE_UNAVAILABLE"));
        } finally {
            aiProperties.setSharedSecret(SERVICE_SECRET);
        }

        var unauthorized = RestClient.create("http://127.0.0.1:" + SERVICE_PORT).post()
                .uri("/internal/v1/workflows/generate")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("prompt", "A normal request.", "approvalRoleCode", ""))
                .exchange((request, response) -> response.getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, unauthorized);
    }

    @Test
    void springBootMapsFastApiTimeoutToGatewayTimeout() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);

        generate(owner, tenantId, workflowId, "__E2E_TIMEOUT__", UUID.randomUUID().toString())
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.code").value("AI_SERVICE_TIMEOUT"));
    }

    @Test
    void springBootMapsFastApiUnavailableResponseWithoutLeakingProviderDetails() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);

        MvcResult result = generate(owner, tenantId, workflowId,
                "__E2E_UNAVAILABLE__", UUID.randomUUID().toString())
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_SERVICE_UNAVAILABLE"))
                .andReturn();

        assertFalse(result.getResponse().getContentAsString().contains("PROVIDER_UNAVAILABLE"));
        assertFalse(result.getResponse().getContentAsString().contains("configured provider"));
    }

    @Test
    void springBootSanitizesMalformedProviderResponses() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);

        MvcResult result = generate(owner, tenantId, workflowId,
                "__E2E_MALFORMED__", UUID.randomUUID().toString())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("AI_SERVICE_FAILURE"))
                .andReturn();

        assertFalse(result.getResponse().getContentAsString().contains("MALFORMED_PROVIDER_PAYLOAD_SECRET"));
    }

    private UUID createWorkflow(TestUser owner, UUID tenantId) throws Exception {
        MvcResult created = mockMvc.perform(post(WORKFLOWS, tenantId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Live HTTP AI workflow",
                                "description", "Generated by the real FastAPI integration service.",
                                "triggerType", "MANUAL"))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
                .path("id").asString());
    }

    private org.springframework.test.web.servlet.ResultActions generate(TestUser owner, UUID tenantId,
                                                                          UUID workflowId, String prompt,
                                                                          String correlationId) throws Exception {
        return mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                .session(owner.session()).with(csrf()).header("X-Correlation-ID", correlationId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("prompt", prompt))));
    }

    private static synchronized void startAiService() {
        if (aiService != null && aiService.isAlive()) return;

        Path backendDirectory = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        Path aiDirectory = backendDirectory.getParent().resolve("ai-service");
        Path virtualEnvPython = aiDirectory.resolve(".venv")
                .resolve(isWindows() ? "Scripts/python.exe" : "bin/python");
        String python = Files.isExecutable(virtualEnvPython)
                ? virtualEnvPython.toString()
                : (isWindows() ? "python" : "python3");

        ProcessBuilder builder = new ProcessBuilder(python, "-m", "tests.live_integration_server")
                .directory(aiDirectory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Map<String, String> environment = builder.environment();
        environment.put("APP_ENV", "test");
        environment.put("AI_PROVIDER", "gemini");
        environment.put("GEMINI_API_KEY", "test-only-not-a-real-provider-key");
        environment.put("AI_SERVICE_SHARED_SECRET", SERVICE_SECRET);
        environment.put("HOST", "127.0.0.1");
        environment.put("PORT", Integer.toString(SERVICE_PORT));

        try {
            aiService = builder.start();
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            RestClient healthClient = RestClient.create("http://127.0.0.1:" + SERVICE_PORT);
            while (System.nanoTime() < deadline) {
                if (!aiService.isAlive()) {
                    throw new IllegalStateException("The test FastAPI service stopped during startup.");
                }
                try {
                    healthClient.get().uri("/health/live").retrieve().toBodilessEntity();
                    return;
                } catch (RuntimeException ignored) {
                    try {
                        Thread.sleep(100);
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Interrupted while waiting for FastAPI startup.", exception);
                    }
                }
            }
            throw new IllegalStateException("The test FastAPI service did not become ready in time.");
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to start the test FastAPI service.", exception);
        }
    }

    private static int availablePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("win");
    }
}