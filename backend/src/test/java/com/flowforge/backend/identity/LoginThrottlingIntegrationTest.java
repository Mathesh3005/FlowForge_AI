package com.flowforge.backend.identity;

import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.integration.PostgresIntegrationTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "flowforge.security.login-throttle.enabled=true",
        "flowforge.security.login-throttle.pair-failure-threshold=5",
        "flowforge.security.login-throttle.address-request-threshold=10"
})
@AutoConfigureMockMvc
@Transactional
class LoginThrottlingIntegrationTest extends PostgresIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void failuresAreGenericAndThrottleIsScopedToTheCredentialAndSource() throws Exception {
        String email = "throttle-" + UUID.randomUUID() + "@example.com";
        User user = new User(email, passwordEncoder.encode(PASSWORD), "Throttle User");
        user.verifyEmail(Instant.now());
        userRepository.saveAndFlush(user);

        JsonNode knownFailure = failedLogin(email, "wrong-password", "198.51.100.10");
        JsonNode unknownFailure = failedLogin("missing-" + UUID.randomUUID() + "@example.com",
                "wrong-password", "198.51.100.10");
        assertEquals(knownFailure.path("code").asText(), unknownFailure.path("code").asText());
        assertEquals(knownFailure.path("detail").asText(), unknownFailure.path("detail").asText());

        for (int attempt = 0; attempt < 5; attempt++) {
            failedLogin(email, "wrong-password", "198.51.100.11");
        }

        mockMvc.perform(post("/api/v1/auth/login").with(csrf()).with(remoteAddress("198.51.100.11"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login").with(csrf()).with(remoteAddress("198.51.100.12"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk());
    }

    @Test
    void failuresFromSharedAddressDoNotBlockValidCredentialsForAnotherUser() throws Exception {
        String email = "shared-nat-" + UUID.randomUUID() + "@example.com";
        User user = new User(email, passwordEncoder.encode(PASSWORD), "Shared NAT User");
        user.verifyEmail(Instant.now());
        userRepository.saveAndFlush(user);

        String sharedAddress = "198.51.100.40";
        for (int attempt = 0; attempt < 5; attempt++) {
            failedLogin("other-" + UUID.randomUUID() + "@example.com", "wrong-password", sharedAddress);
        }

        mockMvc.perform(post("/api/v1/auth/login").with(csrf()).with(remoteAddress(sharedAddress))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk());
    }

    @Test
    void sourceRequestRateLimitRemainsEffective() throws Exception {
        String source = "198.51.100.41";
        for (int attempt = 0; attempt < 10; attempt++) {
            failedLogin("rate-test-" + UUID.randomUUID() + "@example.com", "wrong-password", source);
        }

        mockMvc.perform(post("/api/v1/auth/login").with(csrf()).with(remoteAddress(source))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "rate-test-final@example.com", "password", "wrong-password"))))
                .andExpect(status().isTooManyRequests());
    }

    private JsonNode failedLogin(String email, String password, String remoteAddress) throws Exception {
        var result = mockMvc.perform(post("/api/v1/auth/login").with(csrf()).with(remoteAddress(remoteAddress))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isUnauthorized())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static RequestPostProcessor remoteAddress(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }
}
