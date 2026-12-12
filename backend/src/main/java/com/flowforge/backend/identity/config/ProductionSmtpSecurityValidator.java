package com.flowforge.backend.identity.config;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

@Component
public class ProductionSmtpSecurityValidator {

    public ProductionSmtpSecurityValidator(Environment environment, IdentityProperties identityProperties) {
        if (!environment.acceptsProfiles(Profiles.of("prod", "production"))) {
            return;
        }

        String protocol = environment.getProperty("spring.mail.protocol", "smtp").trim();
        boolean smtpTls = "smtp".equalsIgnoreCase(protocol)
                && (environment.getProperty("spring.mail.properties.mail.smtp.ssl.enable", Boolean.class, false)
                || environment.getProperty("spring.mail.properties.mail.smtp.starttls.enable", Boolean.class, false)
                && environment.getProperty("spring.mail.properties.mail.smtp.starttls.required", Boolean.class, false));
        boolean smtpsTls = "smtps".equalsIgnoreCase(protocol)
                && environment.getProperty("spring.mail.properties.mail.smtps.ssl.enable", Boolean.class, false);
        if (!smtpTls && !smtpsTls) {
            throw new IllegalStateException(
                    "Production SMTP must require STARTTLS or explicitly enable SMTPS/TLS transport.");
        }
        if (identityProperties.registrationEnabled()) {
            String host = environment.getProperty("spring.mail.host", "").trim();
            String username = environment.getProperty("spring.mail.username", "").trim();
            String password = environment.getProperty("spring.mail.password", "");
            boolean smtpAuth = environment.getProperty("spring.mail.properties.mail.smtp.auth", Boolean.class, false);
            if (host.isBlank() || "localhost".equalsIgnoreCase(host) || !smtpAuth
                    || username.isBlank() || password.isBlank()) {
                throw new IllegalStateException(
                        "Enabled production registration requires authenticated SMTP credentials and a configured mail host.");
            }
        }
    }
}
