package com.flowforge.backend.workflow;

import com.flowforge.backend.integration.PostgresIntegrationTest;
import com.flowforge.backend.workflow.service.WorkflowAiServiceClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "flowforge.ai-service.data-processing.enabled=true",
        "flowforge.ai-service.connect-timeout-ms=1000",
        "flowforge.ai-service.read-timeout-ms=5000"
})
class WorkflowAiDevelopmentMockHttpIntegrationTest extends PostgresIntegrationTest {

    private static final String SERVICE_SECRET = UUID.randomUUID() + "-" + UUID.randomUUID();
    private static final int SERVICE_PORT = availablePort();
    private static final List<String> AI_SERVICE_LOGS = new CopyOnWriteArrayList<>();
    private static Process aiService;

    @Autowired
    private WorkflowAiServiceClient aiServiceClient;

    @Autowired
    private ObjectMapper objectMapper;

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
    void springBootCallsEveryAiFeatureOverHttpUsingTheDevelopmentMock() throws Exception {
        String correlationId = UUID.randomUUID().toString();

        JsonNode generatedWorkflow = objectMapper.readTree(
                aiServiceClient.generate("Create a small test workflow.", null, correlationId));
        assertEquals("MANUAL", generatedWorkflow.path("triggerType").asText());
        assertEquals(3, generatedWorkflow.path("steps").size());

        JsonNode assistantResponse = objectMapper.readTree(aiServiceClient.askAssistant(
                "Summarize this workflow.",
                Map.of("steps", List.of(Map.of(
                        "stepKey", "start",
                        "name", "Start",
                        "type", "START",
                        "configuration", Map.of()))),
                correlationId));
        assertTrue(assistantResponse.path("answer").asText().contains("local development mock"));

        JsonNode failureResponse = objectMapper.readTree(aiServiceClient.explainFailure(
                "Explain this synthetic failure.",
                Map.of("failureEvidence", List.of(Map.of("evidenceId", "e-1", "errorCode", "TEST_FAILURE"))),
                correlationId));
        assertTrue(failureResponse.path("explanation").asText().contains("does not analyze"));

        JsonNode optimizationResponse = objectMapper.readTree(aiServiceClient.optimizeWorkflow(
                "Review these synthetic metrics.",
                Map.of("analytics", Map.of(
                        "sampleCounts", Map.of("totalExecutions", 3),
                        "workflowDuration", Map.of("averageMetricId", "duration.average", "averageMs", 1200))),
                correlationId));
        assertTrue(optimizationResponse.path("summary").asText().contains("does not analyze"));

        String textResponseBody = RestClient.create("http://127.0.0.1:" + SERVICE_PORT).post()
                .uri("/internal/v1/text/generate")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + SERVICE_SECRET)
                .header("X-Correlation-ID", correlationId)
                .body(Map.of("prompt", "Review this synthetic workflow."))
                .retrieve()
                .body(String.class);
        JsonNode textResponse = objectMapper.readTree(textResponseBody);
        assertEquals("Local mock response. No external AI provider was contacted.",
                textResponse.path("text").asText());

        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        long correlatedRequests;
        do {
            correlatedRequests = AI_SERVICE_LOGS.stream()
                    .filter(line -> line.contains("\"correlation_id\": \"" + correlationId + "\""))
                    .count();
            if (correlatedRequests == 5) break;
            Thread.sleep(25);
        } while (System.nanoTime() < deadline);
        assertEquals(5, correlatedRequests);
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

        ProcessBuilder builder = new ProcessBuilder(python, "-m", "uvicorn", "app.main:app",
                "--host", "127.0.0.1", "--port", Integer.toString(SERVICE_PORT))
                .directory(aiDirectory.toFile())
                .redirectErrorStream(true);
        Map<String, String> environment = builder.environment();
        environment.put("APP_ENV", "development");
        environment.put("AI_PROVIDER", "mock");
        environment.put("AI_SERVICE_SHARED_SECRET", SERVICE_SECRET);
        environment.put("HOST", "127.0.0.1");
        environment.put("PORT", Integer.toString(SERVICE_PORT));
        environment.remove("GEMINI_API_KEY");
        environment.remove("OPENAI_API_KEY");

        try {
            aiService = builder.start();
            Thread logReader = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                        aiService.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        AI_SERVICE_LOGS.add(line);
                    }
                } catch (IOException ignored) {
                }
            }, "development-mock-ai-service-log-reader");
            logReader.setDaemon(true);
            logReader.start();

            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            RestClient healthClient = RestClient.create("http://127.0.0.1:" + SERVICE_PORT);
            while (System.nanoTime() < deadline) {
                if (!aiService.isAlive()) {
                    throw new IllegalStateException("The development mock FastAPI service stopped during startup.");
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
            throw new IllegalStateException("The development mock FastAPI service did not become ready in time.");
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to start the development mock FastAPI service.", exception);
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
