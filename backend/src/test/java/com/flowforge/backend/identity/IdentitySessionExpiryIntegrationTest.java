package com.flowforge.backend.identity;

import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.integration.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "flowforge.identity.registration-enabled=true",
        "flowforge.security.login-throttle.pair-failure-threshold=2",
        "flowforge.security.login-throttle.address-request-threshold=100",
        "server.servlet.session.timeout=PT1M",
        "server.tomcat.background-processor-delay=100ms"
})
class IdentitySessionExpiryIntegrationTest extends PostgresIntegrationTest {

    private static final String PASSWORD = "Secure-Integration-Password-123!";

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void expiredContainerSessionCannotAuthenticate() throws Exception {
        String email = "session-expiry-" + UUID.randomUUID() + "@example.invalid";
        User user = new User(email, passwordEncoder.encode(PASSWORD), "Session Expiry User");
        user.verifyEmail(Instant.now());
        userRepository.saveAndFlush(user);

        URI baseUri = URI.create("http://127.0.0.1:" + port);
        HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .build();
        HttpResponse<String> csrfResponse = client.send(
                HttpRequest.newBuilder(baseUri.resolve("/api/v1/auth/csrf")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, csrfResponse.statusCode());
        JsonNode csrf = objectMapper.readTree(csrfResponse.body());
        HttpRequest loginRequest = HttpRequest.newBuilder(baseUri.resolve("/api/v1/auth/login"))
                .header("Content-Type", "application/json")
                .header(csrf.path("headerName").asText(), csrf.path("token").asText())
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(
                        Map.of("email", email, "password", PASSWORD))))
                .build();

        assertEquals(200, client.send(loginRequest, HttpResponse.BodyHandlers.ofString()).statusCode());
        HttpRequest currentUserRequest = HttpRequest.newBuilder(baseUri.resolve("/api/v1/auth/me")).GET().build();
        assertEquals(200, client.send(currentUserRequest, HttpResponse.BodyHandlers.ofString()).statusCode());

        Thread.sleep(61_500);

        assertEquals(401, client.send(currentUserRequest, HttpResponse.BodyHandlers.ofString()).statusCode());
    }
}
