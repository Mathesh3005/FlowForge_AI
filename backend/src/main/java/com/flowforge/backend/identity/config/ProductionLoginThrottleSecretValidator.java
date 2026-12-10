package com.flowforge.backend.identity.config;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

@Component
public class ProductionLoginThrottleSecretValidator {

    private static final Pattern REPEATED_PATTERN = Pattern.compile("(?i)^(?<unit>.{1,4})\\k<unit>+$");
    private static final String[] PLACEHOLDER_MARKERS = {
            "change-me", "changeme", "replace-with", "placeholder", "your-secret", "your_key",
            "local-development", "example", "password", "letmein", "not-a-real", "default"
    };

    public ProductionLoginThrottleSecretValidator(Environment environment, LoginThrottleProperties properties) {
        if (environment.acceptsProfiles(Profiles.of("prod", "production"))
                && !isStrongSecret(properties.getHashSecret())) {
            throw new IllegalStateException("Production requires a strong LOGIN_THROTTLE_HASH_SECRET.");
        }
    }

    private static boolean isStrongSecret(String secret) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            return false;
        }
        String normalized = secret.trim().toLowerCase(Locale.ROOT);
        if (normalized.getBytes(StandardCharsets.UTF_8).length < 32
                || REPEATED_PATTERN.matcher(normalized).matches()) {
            return false;
        }
        for (String marker : PLACEHOLDER_MARKERS) {
            if (normalized.contains(marker)) {
                return false;
            }
        }
        return normalized.chars().distinct().count() >= 12;
    }
}
