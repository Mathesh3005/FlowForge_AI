package com.flowforge.backend.identity.config;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

@Component
public class ProductionSmtpSecurityValidator {

    public ProductionSmtpSecurityValidator(Environment environment) {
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
    }
}
