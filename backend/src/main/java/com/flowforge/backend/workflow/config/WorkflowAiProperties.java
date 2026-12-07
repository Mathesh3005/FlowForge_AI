package com.flowforge.backend.workflow.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.net.URI;
import java.util.Locale;

@Validated
@ConfigurationProperties(prefix = "flowforge.ai-service")
public class WorkflowAiProperties {

    private String baseUrl = "";
    private String sharedSecret = "";
    @Min(1) @Max(60_000)
    private int connectTimeoutMs = 2_000;
    @Min(1) @Max(300_000)
    private int readTimeoutMs = 40_000;
    @Min(1) @Max(1_048_576)
    private int maxResponseBytes = 262_144;

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
    }

    public String getSharedSecret() {
        return sharedSecret;
    }

    public void setSharedSecret(String sharedSecret) {
        this.sharedSecret = sharedSecret == null ? "" : sharedSecret.trim();
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(int readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    public int getMaxResponseBytes() {
        return maxResponseBytes;
    }

    public void setMaxResponseBytes(int maxResponseBytes) {
        this.maxResponseBytes = maxResponseBytes;
    }

    public boolean isConfigured() {
        String normalizedSecret = sharedSecret.toLowerCase(Locale.ROOT);
        if (sharedSecret.length() < 32 || normalizedSecret.contains("replace")
                || normalizedSecret.contains("placeholder") || normalizedSecret.contains("change-me")
                || !hasValidBaseUrl()) {
            return false;
        }
        return true;
    }

    public boolean hasValidBaseUrl() {
        if (baseUrl.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(baseUrl);
            return uri.getHost() != null && ("http".equalsIgnoreCase(uri.getScheme())
                    || "https".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
