package com.flowforge.backend.identity.config;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.net.URI;

@Component
public class ProductionIdentitySecurityValidator {

    public ProductionIdentitySecurityValidator(Environment environment, EmailVerificationProperties properties) {
        if (!environment.acceptsProfiles(Profiles.of("prod", "production"))) {
            return;
        }

        if (!"https".equalsIgnoreCase(URI.create(properties.getUrl()).getScheme())) {
            throw new IllegalStateException("Production requires an HTTPS email verification URL.");
        }
    }
}
