package com.flowforge.backend.identity.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductionIdentitySecurityValidatorTest {

    @Test
    void localDevelopmentAllowsHttpVerificationUrl() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("local");

        assertDoesNotThrow(() -> new ProductionIdentitySecurityValidator(environment,
                properties("http://localhost:5173/verify-email")));
    }

    @Test
    void productionRejectsHttpVerificationUrl() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class, () -> new ProductionIdentitySecurityValidator(environment,
                properties("http://flowforge.example/verify-email")));
    }

    @Test
    void productionAcceptsHttpsVerificationUrl() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("production");

        assertDoesNotThrow(() -> new ProductionIdentitySecurityValidator(environment,
                properties("https://flowforge.example/verify-email")));
    }

    private static EmailVerificationProperties properties(String url) {
        EmailVerificationProperties properties = new EmailVerificationProperties();
        properties.setUrl(url);
        return properties;
    }
}
