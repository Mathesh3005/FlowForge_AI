package com.flowforge.backend.identity;

import tools.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.identity.service.IdentityVerificationEmailSender;
import com.flowforge.backend.integration.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "flowforge.identity.registration-enabled=true",
        "flowforge.security.login-throttle.pair-failure-threshold=2",
        "flowforge.security.login-throttle.address-request-threshold=100",
        "flowforge.security.login-throttle.base-delay-seconds=1",
        "flowforge.security.login-throttle.maximum-delay-seconds=8",
        "flowforge.identity.email-verification.resend-window=PT1H",
        "flowforge.identity.email-verification.resend-cooldown=PT1H",
        "flowforge.identity.email-verification.account-resend-limit=1",
        "flowforge.identity.email-verification.source-resend-limit=1"
})
@AutoConfigureMockMvc
@Transactional
class IdentityAuthenticationIntegrationTest extends PostgresIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private IdentityVerificationEmailSender emailSender;

    @Test
    void registrationRequiresSingleUseEmailVerificationBeforeLogin() throws Exception {
        String email = newEmail();
        String request = objectMapper.writeValueAsString(Map.of(
                "displayName", "Example User",
                "email", email,
                "password", PASSWORD
        ));

        MvcResult registration = mockMvc.perform(post("/api/v1/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").isNotEmpty())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        User savedUser = userRepository.findByEmail(email).orElseThrow();
        org.junit.jupiter.api.Assertions.assertTrue(passwordEncoder.matches(PASSWORD, savedUser.getPasswordHash()));
        assertNull(savedUser.getEmailVerifiedAt());

        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailSender).sendVerificationEmail(eq(email), linkCaptor.capture());
        String rawToken = URI.create(linkCaptor.getValue()).getFragment().substring("token=".length());
        assertFalse(registration.getResponse().getContentAsString().contains(rawToken));
        String storedTokenHash = jdbcTemplate.queryForObject(
                "SELECT token_hash FROM email_verification_tokens WHERE user_id = ?",
                String.class, savedUser.getId());
        assertNotEquals(rawToken, storedTokenHash);

        String loginRequest = objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", rawToken))))
                .andExpect(status().isNoContent());
        User verifiedUser = userRepository.findById(savedUser.getId()).orElseThrow();
        org.junit.jupiter.api.Assertions.assertNotNull(verifiedUser.getEmailVerifiedAt());
        org.junit.jupiter.api.Assertions.assertEquals("ACTIVE", verifiedUser.getStatus().name());

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", rawToken))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_TOKEN"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest))
                .andExpect(status().isOk());
    }

    @Test
    void expiredVerificationTokenCannotActivateAnAccount() throws Exception {
        String email = newEmail();
        register(email);
        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailSender).sendVerificationEmail(eq(email), linkCaptor.capture());
        String rawToken = tokenFromLink(linkCaptor.getValue());
        User user = userRepository.findByEmail(email).orElseThrow();
        jdbcTemplate.update("UPDATE email_verification_tokens SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second', "
                        + "created_at = CURRENT_TIMESTAMP - INTERVAL '2 seconds' WHERE user_id = ?",
                user.getId());
        entityManager.clear();

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", rawToken))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_TOKEN"));
        assertNull(userRepository.findById(user.getId()).orElseThrow().getEmailVerifiedAt());
    }

    @Test
    void resendCooldownPreservesExistingValidTokenAndLimitsRepeatedRequests() throws Exception {
        String email = newEmail();
        register(email);
        User user = userRepository.findByEmail(email).orElseThrow();
        String originalTokenHash = jdbcTemplate.queryForObject(
                "SELECT token_hash FROM email_verification_tokens WHERE user_id = ?", String.class, user.getId());

        mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .with(csrf())
                        .with(remoteAddress("198.51.100.70"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .with(csrf())
                        .with(remoteAddress("198.51.100.71"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isAccepted());

        assertEquals(originalTokenHash, jdbcTemplate.queryForObject(
                "SELECT token_hash FROM email_verification_tokens WHERE user_id = ?", String.class, user.getId()));
        verify(emailSender, times(1)).sendVerificationEmail(eq(email), org.mockito.ArgumentMatchers.anyString());

        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailSender).sendVerificationEmail(eq(email), linkCaptor.capture());
        String originalToken = tokenFromLink(linkCaptor.getValue());
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", originalToken))))
                .andExpect(status().isNoContent());
    }

    @Test
    void resendLimitIsSharedAcrossUnknownEmailsFromOneSource() throws Exception {
        String source = "198.51.100.72";
        for (String email : new String[]{newEmail(), newEmail()}) {
            mockMvc.perform(post("/api/v1/auth/resend-verification")
                            .with(csrf())
                            .with(remoteAddress(source))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("email", email))))
                    .andExpect(status().isAccepted());
        }
        verify(emailSender, org.mockito.Mockito.never())
                .sendVerificationEmail(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void loginCreatesSessionAndCurrentUserReturnsDto() throws Exception {
        String email = newEmail();
        User user = new User(email, passwordEncoder.encode(PASSWORD), "Example User");
        user.verifyEmail(Instant.now());
        userRepository.saveAndFlush(user);
        String request = objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.memberships").isArray())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertNotNull(session);

        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.membershipsTruncated").value(false));
        mockMvc.perform(get("/api/v1/auth/me/memberships").session(session).param("page", "0").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void invalidCredentialsReturnGenericUnauthorizedResponse() throws Exception {
        String email = newEmail();
        String request = objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.detail").value("The email or password is incorrect."));
    }

    @Test
    void loginThrottleEscalatesPerAddressWithoutLockingAccountAcrossAddresses() throws Exception {
        String email = newEmail();
        User user = new User(email, passwordEncoder.encode(PASSWORD), "Example User");
        user.verifyEmail(Instant.now());
        userRepository.saveAndFlush(user);
        String attackerAddress = "198.51.100.31";

        performLogin(email, "incorrect-password", attackerAddress)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.detail").value("The email or password is incorrect."));
        performLogin(email, "incorrect-password", attackerAddress)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        Double initialDelay = jdbcTemplate.queryForObject("""
                SELECT MIN(EXTRACT(EPOCH FROM blocked_until - CURRENT_TIMESTAMP))
                FROM login_throttle_buckets
                WHERE failure_count = 2 AND blocked_until > CURRENT_TIMESTAMP
                """, Double.class);
        org.junit.jupiter.api.Assertions.assertNotNull(initialDelay);
        org.junit.jupiter.api.Assertions.assertTrue(initialDelay > 0.5 && initialDelay <= 1.5);

        jdbcTemplate.update("UPDATE login_throttle_buckets SET blocked_until = CURRENT_TIMESTAMP - INTERVAL '1 second' "
                + "WHERE failure_count = 2");
        performLogin(email, "incorrect-password", attackerAddress)
                .andExpect(status().isUnauthorized());
        Double escalatedDelay = jdbcTemplate.queryForObject("""
                SELECT MIN(EXTRACT(EPOCH FROM blocked_until - CURRENT_TIMESTAMP))
                FROM login_throttle_buckets
                WHERE failure_count = 3 AND blocked_until > CURRENT_TIMESTAMP
                """, Double.class);
        org.junit.jupiter.api.Assertions.assertNotNull(escalatedDelay);
        org.junit.jupiter.api.Assertions.assertTrue(escalatedDelay > initialDelay + 0.5);

        performLogin(email, PASSWORD, "198.51.100.32")
                .andExpect(status().isOk());
        performLogin(email, PASSWORD, attackerAddress)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.detail").value("The email or password is incorrect."));

        performLogin(newEmail(), "incorrect-password", "198.51.100.33")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.detail").value("The email or password is incorrect."));
    }

    @Test
    void invalidRegistrationInputReturnsFieldErrors() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"displayName":" ","email":"not-an-email","password":"short"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors").isArray());
    }

    @Test
    void unauthenticatedCurrentUserRequestReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void csrfEndpointReturnsTheRequiredHeaderAndToken() throws Exception {
        mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").isNotEmpty())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void logoutWithoutCsrfTokenIsRejectedAndKeepsTheSessionAuthenticated() throws Exception {
        String email = newEmail();
        User user = new User(email, passwordEncoder.encode(PASSWORD), "CSRF Test User");
        user.verifyEmail(Instant.now());
        userRepository.saveAndFlush(user);
        MockHttpSession session = (MockHttpSession) performLogin(email, PASSWORD, "198.51.100.41")
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);

        mockMvc.perform(post("/api/v1/auth/logout").session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk());
    }

    private String newEmail() {
        return "identity-" + UUID.randomUUID() + "@example.com";
    }

    private void register(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "displayName", "Example User", "email", email, "password", PASSWORD))))
                .andExpect(status().isCreated());
    }

    private org.springframework.test.web.servlet.ResultActions performLogin(String email, String password,
                                                                              String remoteAddress)
            throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .with(csrf())
                .with(request -> {
                    request.setRemoteAddr(remoteAddress);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor remoteAddress(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    private static String tokenFromLink(String link) {
        return URI.create(link).getFragment().substring("token=".length());
    }
}
