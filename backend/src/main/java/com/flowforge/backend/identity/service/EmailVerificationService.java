package com.flowforge.backend.identity.service;

import com.flowforge.backend.identity.config.EmailVerificationProperties;
import com.flowforge.backend.identity.entity.EmailVerificationToken;
import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.entity.UserStatus;
import com.flowforge.backend.identity.exception.IdentityException;
import com.flowforge.backend.identity.repository.EmailVerificationTokenRepository;
import com.flowforge.backend.identity.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class EmailVerificationService {

    private static final int TOKEN_BYTES = 32;
    private static final int MAX_TOKEN_LENGTH = 128;

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository tokenRepository;
    private final IdentityVerificationEmailSender emailSender;
    private final EmailVerificationProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public EmailVerificationService(UserRepository userRepository,
                                    EmailVerificationTokenRepository tokenRepository,
                                    IdentityVerificationEmailSender emailSender,
                                    EmailVerificationProperties properties) {
        this(userRepository, tokenRepository, emailSender, properties, Clock.systemUTC());
    }

    EmailVerificationService(UserRepository userRepository,
                             EmailVerificationTokenRepository tokenRepository,
                             IdentityVerificationEmailSender emailSender,
                             EmailVerificationProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.emailSender = emailSender;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public void issue(User user) {
        User lockedUser = userRepository.findByIdForUpdate(user.getId()).orElseThrow();
        if (lockedUser.isEmailVerified() || (lockedUser.getStatus() != UserStatus.PENDING_VERIFICATION
                && lockedUser.getStatus() != UserStatus.ACTIVE)) {
            return;
        }
        Instant now = clock.instant();
        if (tokenRepository.findPendingByUserIdForUpdate(lockedUser.getId())
                .filter(token -> now.isBefore(token.getExpiresAt())).isPresent()) {
            return;
        }
        tokenRepository.deleteUnconsumedByUserId(lockedUser.getId());
        String rawToken = newToken();
        tokenRepository.saveAndFlush(new EmailVerificationToken(lockedUser.getId(), hash(rawToken),
                now.plus(properties.getTokenTtl())));
        try {
            emailSender.sendVerificationEmail(lockedUser.getEmail(), properties.verificationLink(rawToken));
        } catch (RuntimeException exception) {
            throw new IdentityException(HttpStatus.SERVICE_UNAVAILABLE, "VERIFICATION_EMAIL_UNAVAILABLE",
                    "Unable to deliver the email verification message.", exception);
        }
    }

    @Transactional
    public void verify(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > MAX_TOKEN_LENGTH) {
            throw invalidToken();
        }
        String tokenHash = hash(rawToken);
        UUID userId = tokenRepository.findUserIdByTokenHash(tokenHash)
                .orElseThrow(EmailVerificationService::invalidToken);
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(EmailVerificationService::invalidToken);
        EmailVerificationToken token = tokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(EmailVerificationService::invalidToken);
        if (!token.getUserId().equals(userId)) {
            throw invalidToken();
        }
        Instant now = clock.instant();
        if (token.getConsumedAt() != null || !now.isBefore(token.getExpiresAt())) {
            throw invalidToken();
        }
        if (user.getStatus() != UserStatus.PENDING_VERIFICATION && user.getStatus() != UserStatus.ACTIVE) {
            throw invalidToken();
        }
        user.verifyEmail(now);
        token.consume(now);
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }

    private static IdentityException invalidToken() {
        return new IdentityException(HttpStatus.BAD_REQUEST, "INVALID_VERIFICATION_TOKEN",
                "The email verification link is invalid or has expired.");
    }
}
