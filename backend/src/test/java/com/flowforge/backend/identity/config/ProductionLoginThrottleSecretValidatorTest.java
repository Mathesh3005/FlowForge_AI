package com.flowforge.backend.identity.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductionLoginThrottleSecretValidatorTest {

    @Test
    void productionRejectsMissingBlankWeakAndPlaceholderSecrets() {
        MockEnvironment environment = productionEnvironment();

        assertThrows(IllegalStateException.class, () -> validate(environment, ""));
        assertThrows(IllegalStateException.class, () -> validate(environment, "short"));
        assertThrows(IllegalStateException.class, () -> validate(environment, "a".repeat(48)));
        assertThrows(IllegalStateException.class,
                () -> validate(environment, "replace-with-a-long-placeholder-secret-value-123456"));
        assertThrows(IllegalStateException.class,
                () -> validate(environment, "local-development-login-throttle-key-123456789"));
    }

    @Test
    void productionAcceptsAHighEntropySecret() {
        assertDoesNotThrow(() -> validate(productionEnvironment(),
                "A8f2M9pQ4xL7cV1nR6tY3kD0wB5hJ2sZ"));
    }

    @Test
    void localProfileRetainsDevelopmentDefaults() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("local");

        assertDoesNotThrow(() -> validate(environment, "local-development-login-throttle-key"));
    }

    private static MockEnvironment productionEnvironment() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        return environment;
    }

    private static void validate(MockEnvironment environment, String secret) {
        LoginThrottleProperties properties = new LoginThrottleProperties();
        properties.setHashSecret(secret);
        new ProductionLoginThrottleSecretValidator(environment, properties);
    }
}
