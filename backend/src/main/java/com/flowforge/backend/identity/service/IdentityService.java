package com.flowforge.backend.identity.service;

import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.exception.IdentityException;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.identity.entity.UserStatus;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class IdentityService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationService emailVerificationService;
    private final EmailVerificationResendRateLimiter emailVerificationResendRateLimiter;

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    public IdentityService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            EmailVerificationService emailVerificationService,
            EmailVerificationResendRateLimiter emailVerificationResendRateLimiter
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailVerificationService = emailVerificationService;
        this.emailVerificationResendRateLimiter = emailVerificationResendRateLimiter;
    }

    @Transactional
    public User register(
            String email,
            String rawPassword,
            String displayName
    ) {

        String normalizedEmail = normalizeEmail(email);
        String normalizedName = validateDisplayName(displayName);

        validatePassword(rawPassword);

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IdentityException(
                    HttpStatus.CONFLICT,
                    "REGISTRATION_FAILED",
                    "Unable to register with these details."
            );
        }

        String passwordHash = passwordEncoder.encode(rawPassword);

        User user = User.pendingVerification(
                normalizedEmail,
                passwordHash,
                normalizedName
        );

        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw new IdentityException(
                    HttpStatus.CONFLICT,
                    "REGISTRATION_FAILED",
                    "Unable to register with these details.",
                    exception
            );
        }
        emailVerificationService.issue(user);
        return user;
    }

    @Transactional
    public void requestEmailVerification(String email, String remoteAddress) {
        String normalizedEmail = normalizeEmail(email);
        Optional<User> eligibleUser = userRepository.findByEmail(normalizedEmail)
                .filter(user -> !user.isEmailVerified())
                .filter(user -> user.getStatus() == UserStatus.PENDING_VERIFICATION
                        || user.getStatus() == UserStatus.ACTIVE);
        boolean withinResendLimits = emailVerificationResendRateLimiter.tryAcquire(
                eligibleUser.map(User::getId).orElse(null), remoteAddress);
        if (withinResendLimits) {
            eligibleUser.ifPresent(emailVerificationService::issue);
        }
    }

    public void verifyEmail(String token) {
        emailVerificationService.verify(token);
    }

    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String email) {

        String normalizedEmail = normalizeEmail(email);

        return userRepository.findByEmail(normalizedEmail);
    }

    private String normalizeEmail(String email) {

        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email is required.");
        }

        String normalized = email.trim().toLowerCase(Locale.ROOT);

        if (!EMAIL_PATTERN.matcher(normalized).matches()
                || normalized.length() > 320) {
            throw new IllegalArgumentException("Invalid email address.");
        }

        return normalized;
    }

    private String validateDisplayName(String displayName) {

        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("Display name is required.");
        }

        String normalized = displayName.trim();

        if (normalized.length() > 160) {
            throw new IllegalArgumentException(
                    "Display name cannot exceed 160 characters."
            );
        }

        return normalized;
    }

    private void validatePassword(String password) {

        if (password == null || password.length() < 12) {
            throw new IllegalArgumentException(
                    "Password must contain at least 12 characters."
            );
        }

        int byteLength = password.getBytes(StandardCharsets.UTF_8).length;

        if (byteLength > 72) {
            throw new IllegalArgumentException(
                    "Password exceeds the supported BCrypt input length."
            );
        }
    }
}