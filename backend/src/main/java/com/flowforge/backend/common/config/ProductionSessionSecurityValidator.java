package com.flowforge.backend.common.config;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

@Component
public class ProductionSessionSecurityValidator {

    private static final String SECURE_COOKIE = "server.servlet.session.cookie.secure";
    private static final String HTTP_ONLY_COOKIE = "server.servlet.session.cookie.http-only";
    private static final String SAME_SITE_COOKIE = "server.servlet.session.cookie.same-site";
    private static final String HTTPS_TERMINATION = "flowforge.security.https-termination";

    public ProductionSessionSecurityValidator(Environment environment) {
        if (!environment.acceptsProfiles(Profiles.of("prod", "production"))) {
            return;
        }

        if (!environment.getProperty(SECURE_COOKIE, Boolean.class, false)) {
            throw new IllegalStateException("Production requires Secure session cookies.");
        }
        require(environment.getProperty(HTTP_ONLY_COOKIE, Boolean.class, true),
                "Production requires HttpOnly session cookies.");
        String sameSite = environment.getProperty(SAME_SITE_COOKIE, "lax").trim();
        require("lax".equalsIgnoreCase(sameSite) || "strict".equalsIgnoreCase(sameSite),
                "Production requires SameSite=Lax or SameSite=Strict session cookies.");

        String termination = environment.getProperty(HTTPS_TERMINATION, "").trim();
        if ("direct".equalsIgnoreCase(termination)) {
            require(environment.getProperty("server.ssl.enabled", Boolean.class, false),
                    "Direct production HTTPS requires server.ssl.enabled=true.");
            return;
        }

        if ("proxy".equalsIgnoreCase(termination)) {
            require("native".equalsIgnoreCase(environment.getProperty("server.forward-headers-strategy", "")),
                    "Proxy-terminated HTTPS requires native forwarded-header handling.");
            require(!environment.getProperty("server.tomcat.remoteip.internal-proxies", "").isBlank(),
                    "Proxy-terminated HTTPS requires an explicit trusted-proxy allowlist.");
            return;
        }

        throw new IllegalStateException("Production must configure HTTPS termination as direct or proxy.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
