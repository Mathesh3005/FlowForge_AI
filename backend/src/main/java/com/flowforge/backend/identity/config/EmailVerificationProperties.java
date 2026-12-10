package com.flowforge.backend.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.net.URI;
import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "flowforge.identity.email-verification")
public class EmailVerificationProperties {

    private String url = "http://localhost:5173/verify-email";
    private Duration tokenTtl = Duration.ofHours(24);
    private Duration resendWindow = Duration.ofHours(1);
    private Duration resendCooldown = Duration.ofMinutes(1);
    @Min(1) @Max(100)
    private int accountResendLimit = 3;
    @Min(1) @Max(10_000)
    private int sourceResendLimit = 30;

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

    public Duration getResendWindow() {
        return resendWindow;
    }

    public void setResendWindow(Duration resendWindow) {
        if (resendWindow == null || resendWindow.compareTo(Duration.ofMinutes(1)) < 0
                || resendWindow.compareTo(Duration.ofDays(1)) > 0) {
            throw new IllegalArgumentException("Email verification resend window must be between 1 minute and 1 day.");
        }
        this.resendWindow = resendWindow;
    }

    public Duration getResendCooldown() {
        return resendCooldown;
    }

    public void setResendCooldown(Duration resendCooldown) {
        if (resendCooldown == null || resendCooldown.isNegative()
                || resendCooldown.compareTo(Duration.ofHours(1)) > 0) {
            throw new IllegalArgumentException("Email verification resend cooldown must be between 0 and 1 hour.");
        }
        this.resendCooldown = resendCooldown;
    }

    public int getAccountResendLimit() {
        return accountResendLimit;
    }

    public void setAccountResendLimit(int accountResendLimit) {
        this.accountResendLimit = accountResendLimit;
    }

    public int getSourceResendLimit() {
        return sourceResendLimit;
    }

    public void setSourceResendLimit(int sourceResendLimit) {
        this.sourceResendLimit = sourceResendLimit;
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
