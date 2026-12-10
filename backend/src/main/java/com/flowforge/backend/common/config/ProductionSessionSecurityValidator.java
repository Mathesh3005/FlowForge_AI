package com.flowforge.backend.common.config;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

@Component
public class ProductionSessionSecurityValidator {

    private static final String SECURE_COOKIE = "server.servlet.session.cookie.secure";
    private static final String HTTP_ONLY_COOKIE = "server.servlet.session.cookie.http-only";
    private static final String SAME_SITE_COOKIE = "server.servlet.session.cookie.same-site";
    private static final String HTTPS_TERMINATION = "flowforge.security.https-termination";
    private static final String SESSION_IDLE_TIMEOUT = "server.servlet.session.timeout";
    private static final List<String> UNTRUSTED_PROXY_PROBES = List.of(
            "8.8.8.8", "1.1.1.1", "198.51.100.10", "203.0.113.10", "2001:4860:4860::8888");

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
        requireSessionIdleTimeout(environment.getProperty(SESSION_IDLE_TIMEOUT, "PT30M"));

        String termination = environment.getProperty(HTTPS_TERMINATION, "").trim();
        if ("direct".equalsIgnoreCase(termination)) {
            require(environment.getProperty("server.ssl.enabled", Boolean.class, false),
                    "Direct production HTTPS requires server.ssl.enabled=true.");
            return;
        }

        if ("proxy".equalsIgnoreCase(termination)) {
            require("native".equalsIgnoreCase(environment.getProperty("server.forward-headers-strategy", "")),
                    "Proxy-terminated HTTPS requires native forwarded-header handling.");
            requireTrustedProxyAllowlist(environment.getProperty("server.tomcat.remoteip.internal-proxies", ""));
            return;
        }

        throw new IllegalStateException("Production must configure HTTPS termination as direct or proxy.");
    }

    private static void requireSessionIdleTimeout(String configuredTimeout) {
        Duration timeout;
        try {
            timeout = Duration.parse(configuredTimeout.trim());
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Production requires a valid ISO-8601 session idle timeout.");
        }
        require(!timeout.isNegative() && !timeout.isZero() && timeout.compareTo(Duration.ofHours(12)) <= 0,
                "Production session idle timeout must be greater than zero and no more than 12 hours.");
    }

    private static void requireTrustedProxyAllowlist(String configuredPattern) {
        if (configuredPattern.isBlank() || configuredPattern.length() > 512) {
            throw new IllegalStateException("Proxy-terminated HTTPS requires a bounded trusted-proxy allowlist.");
        }
        Pattern pattern;
        try {
            pattern = Pattern.compile(configuredPattern);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("The trusted-proxy allowlist must be a valid regular expression.");
        }
        if (UNTRUSTED_PROXY_PROBES.stream().anyMatch(address -> pattern.matcher(address).matches())) {
            throw new IllegalStateException("The trusted-proxy allowlist matches public addresses and is too permissive.");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
