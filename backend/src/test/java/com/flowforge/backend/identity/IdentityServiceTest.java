package com.flowforge.backend.identity;

import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.exception.IdentityException;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.identity.service.EmailVerificationService;
import com.flowforge.backend.identity.service.EmailVerificationResendRateLimiter;
import com.flowforge.backend.identity.service.IdentityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdentityServiceTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Mock
    private UserRepository userRepository;

    @Mock
    private EmailVerificationService emailVerificationService;

    @Mock
    private EmailVerificationResendRateLimiter emailVerificationResendRateLimiter;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private IdentityService identityService;

    @BeforeEach
    void setUp() {
        identityService = new IdentityService(userRepository, passwordEncoder, emailVerificationService,
                emailVerificationResendRateLimiter);
    }

    @Test
    void registerNormalizesEmailAndStoresOnlyPasswordHash() {
        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        User user = identityService.register(" Person@Example.com ", PASSWORD, "  Example User  ");

        assertEquals("person@example.com", user.getEmail());
        assertEquals("Example User", user.getDisplayName());
        assertEquals("PENDING_VERIFICATION", user.getStatus().name());
        assertFalse(user.getPasswordHash().equals(PASSWORD));
        assertTrue(passwordEncoder.matches(PASSWORD, user.getPasswordHash()));
        verify(userRepository).existsByEmail("person@example.com");
        verify(emailVerificationService).issue(user);
    }

    @Test
    void registerRejectsPasswordsOutsideBcryptByteLimit() {
        String password = "é".repeat(37);

        assertThrows(IllegalArgumentException.class,
                () -> identityService.register("person@example.com", password, "Example User"));
    }

    @Test
    void registerReportsDuplicateEmailAsConflict() {
        when(userRepository.existsByEmail("person@example.com")).thenReturn(true);

        IdentityException exception = assertThrows(IdentityException.class,
                () -> identityService.register("person@example.com", PASSWORD, "Example User"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("REGISTRATION_FAILED", exception.getCode());
    }
}
