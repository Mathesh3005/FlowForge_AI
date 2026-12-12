package com.flowforge.backend.integration;

import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LiveFrontendIntegrationTest {

    private static final String TEST_PASSWORD = "flowforge-live-test-password-2026!";
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18-alpine")
            .withDatabaseName("flowforge_live_e2e")
            .withUsername("flowforge_test")
            .withPassword("flowforge_test");

    static {
        POSTGRES.start();
    }

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @LocalServerPort
    private int serverPort;

    @DynamicPropertySource
    static void configureLiveDatabaseAndDispatcher(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "0");
        registry.add("flowforge.workflow.dispatcher.enabled", () -> "true");
        registry.add("flowforge.workflow.dispatcher.fixed-delay-ms", () -> "100");
    }

    @Test
    @Timeout(value = 5, unit = TimeUnit.MINUTES)
    void exercisesLiveReactAuthenticationTenantWorkflowAndApprovalFlows() throws Exception {
        String email = "live-frontend-" + UUID.randomUUID() + "@example.com";
        User user = new User(email, passwordEncoder.encode(TEST_PASSWORD), "Live Frontend User");
        user.verifyEmail(Instant.now());
        userRepository.saveAndFlush(user);

        Path backendDirectory = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        Path frontendDirectory = backendDirectory.getParent().resolve("frontend");
        Path playwrightCli = frontendDirectory.resolve("node_modules")
                .resolve("@playwright").resolve("test").resolve("cli.js");
        assertTrue(playwrightCli.toFile().isFile(), "Playwright must be installed in the frontend project.");

        ProcessBuilder builder = new ProcessBuilder("node", playwrightCli.toString(), "test")
                .directory(frontendDirectory.toFile())
                .redirectErrorStream(true);
        Map<String, String> environment = builder.environment();
        for (String secret : List.of("GEMINI_API_KEY", "GOOGLE_API_KEY", "OPENAI_API_KEY",
                "AI_SERVICE_SHARED_SECRET", "DB_PASSWORD", "SPRING_DATASOURCE_PASSWORD")) {
            environment.remove(secret);
        }
        String apiOrigin = "http://127.0.0.1:" + serverPort;
        environment.put("E2E_API_ORIGIN", apiOrigin);
        environment.put("E2E_TEST_EMAIL", email);
        environment.put("E2E_TEST_PASSWORD", TEST_PASSWORD);
        environment.put("E2E_FRONTEND_PORT", Integer.toString(availablePort()));
        environment.put("VITE_API_BASE_URL", "/api/v1");
        environment.put("VITE_API_PROXY_TARGET", apiOrigin);

        Process playwright = builder.start();
        CompletableFuture<String> playwrightOutput = CompletableFuture.supplyAsync(() -> {
            try {
                return new String(playwright.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException exception) {
                return "Unable to read Playwright output: " + exception.getMessage();
            }
        });
        try {
            boolean completed = playwright.waitFor(4, TimeUnit.MINUTES);
            if (!completed) playwright.destroyForcibly();
            String output = playwrightOutput.get(30, TimeUnit.SECONDS);
            System.out.print(output);
            assertTrue(completed, "The live Playwright journey timed out.\n" + output);
            assertEquals(0, playwright.exitValue(), "The live Playwright journey must pass.\n" + output);
        } finally {
            if (playwright.isAlive()) {
                playwright.destroyForcibly();
            }
        }
    }

    private static int availablePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}