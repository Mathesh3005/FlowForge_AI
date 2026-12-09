package com.flowforge.backend.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.net.URI;
import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "flowforge.identity.email-verification")
public class EmailVerificationProperties {

    private String url = "http://localhost:5173/verify-email";
    private Duration tokenTtl = Duration.ofHours(24);

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        String normalized = url == null ? "" : url.trim();
        URI uri;
        try {
            uri = URI.create(normalized);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Email verification URL must be an absolute HTTP(S) URL.", exception);
        }
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null
                || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException("Email verification URL must be an absolute HTTP(S) URL without query or fragment.");
        }
        this.url = normalized;
    }

    public Duration getTokenTtl() {
        return tokenTtl;
    }

    public void setTokenTtl(Duration tokenTtl) {
        if (tokenTtl == null || tokenTtl.compareTo(Duration.ofMinutes(15)) < 0
                || tokenTtl.compareTo(Duration.ofDays(7)) > 0) {
            throw new IllegalArgumentException("Email verification token lifetime must be between 15 minutes and 7 days.");
        }
        this.tokenTtl = tokenTtl;
    }

    public String verificationLink(String token) {
        return url + "#token=" + token;
    }
}
