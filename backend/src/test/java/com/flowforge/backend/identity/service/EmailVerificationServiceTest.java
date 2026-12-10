package com.flowforge.backend.identity.service;

import com.flowforge.backend.identity.config.EmailVerificationProperties;
import com.flowforge.backend.identity.entity.EmailVerificationToken;
import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.exception.IdentityException;
import com.flowforge.backend.identity.repository.EmailVerificationTokenRepository;
import com.flowforge.backend.identity.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Mock
    private UserRepository userRepository;

    @Mock
    private EmailVerificationTokenRepository tokenRepository;

    @Mock
    private IdentityVerificationEmailSender emailSender;

    private EmailVerificationService verificationService;

    @BeforeEach
    void setUp() {
        verificationService = new EmailVerificationService(userRepository, tokenRepository, emailSender,
                new EmailVerificationProperties(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void rejectsExpiredTokensWithoutChangingUserState() {
        UUID userId = UUID.randomUUID();
        User user = User.pendingVerification("person@example.com", "password-hash", "Person");
        EmailVerificationToken token = new EmailVerificationToken(userId, "stored-hash", NOW.minusSeconds(1));
        when(tokenRepository.findUserIdByTokenHash(anyString())).thenReturn(Optional.of(userId));
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(tokenRepository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(token));

        IdentityException exception = assertThrows(IdentityException.class,
                () -> verificationService.verify("raw-verification-token"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("INVALID_VERIFICATION_TOKEN", exception.getCode());
        assertEquals("PENDING_VERIFICATION", user.getStatus().name());
        assertNull(token.getConsumedAt());
    }

    @Test
    void consumesTokenAndActivatesUserOnlyAfterValidVerification() {
        UUID userId = UUID.randomUUID();
        User user = User.pendingVerification("person@example.com", "password-hash", "Person");
        EmailVerificationToken token = new EmailVerificationToken(userId, "stored-hash", NOW.plusSeconds(60));
        when(tokenRepository.findUserIdByTokenHash(anyString())).thenReturn(Optional.of(userId));
        when(tokenRepository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(token));
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));

        verificationService.verify("raw-verification-token");

        assertEquals("ACTIVE", user.getStatus().name());
        assertNotNull(user.getEmailVerifiedAt());
        assertEquals(NOW, user.getEmailVerifiedAt());
        assertEquals(NOW, token.getConsumedAt());
    }
}
