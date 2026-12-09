package com.flowforge.backend.common.config;

import com.flowforge.backend.identity.config.LoginThrottleProperties;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class ProductionAbuseProtectionValidator {

    public ProductionAbuseProtectionValidator(Environment environment, LoginThrottleProperties properties) {
        if (!environment.acceptsProfiles(Profiles.of("prod", "production"))) {
            return;
        }

        String secret = properties.getHashSecret();
        String normalized = secret.toLowerCase(Locale.ROOT);
        if (!properties.isEnabled() || secret.length() < 32 || normalized.contains("placeholder")
                || normalized.contains("change-me") || normalized.contains("local-development")) {
            throw new IllegalStateException("Production requires enabled login throttling and a strong hash secret.");
        }
    }
}
