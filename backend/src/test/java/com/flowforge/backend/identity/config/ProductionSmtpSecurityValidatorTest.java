package com.flowforge.backend.identity.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductionSmtpSecurityValidatorTest {

    @Test
    void productionRejectsPlainSmtpAndOptionalStartTls() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.mail.protocol", "smtp")
                .withProperty("spring.mail.properties.mail.smtp.starttls.enable", "true")
                .withProperty("spring.mail.properties.mail.smtp.starttls.required", "false");
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class, () -> new ProductionSmtpSecurityValidator(environment));
    }

    @Test
    void productionAcceptsRequiredStartTls() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.mail.protocol", "smtp")
                .withProperty("spring.mail.properties.mail.smtp.starttls.enable", "true")
                .withProperty("spring.mail.properties.mail.smtp.starttls.required", "true");
        environment.setActiveProfiles("production");

        assertDoesNotThrow(() -> new ProductionSmtpSecurityValidator(environment));
    }

    @Test
    void productionAcceptsExplicitSmtps() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.mail.protocol", "smtps")
                .withProperty("spring.mail.properties.mail.smtps.ssl.enable", "true");
        environment.setActiveProfiles("prod");

        assertDoesNotThrow(() -> new ProductionSmtpSecurityValidator(environment));
    }

    @Test
    void nonProductionMayUseLocalPlainSmtp() {
        MockEnvironment environment = new MockEnvironment().withProperty("spring.mail.protocol", "smtp");
        environment.setActiveProfiles("local");

        assertDoesNotThrow(() -> new ProductionSmtpSecurityValidator(environment));
    }
}
