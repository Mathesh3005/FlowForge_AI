package com.flowforge.backend.identity.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "flowforge.security.login-throttle")
public class LoginThrottleProperties {

    private boolean enabled = true;
    private String hashSecret = "local-development-login-throttle-key";
    @Min(1) @Max(100)
    private int pairFailureThreshold = 5;
    @Min(1) @Max(100_000)
    private int addressRequestThreshold = 300;
    @Min(1) @Max(86_400)
    private int failureWindowSeconds = 900;
    @Min(1) @Max(3_600)
    private int baseDelaySeconds = 2;
    @Min(1) @Max(86_400)
    private int maximumDelaySeconds = 900;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getHashSecret() {
        return hashSecret;
    }

    public void setHashSecret(String hashSecret) {
        this.hashSecret = hashSecret == null ? "" : hashSecret.trim();
    }

    public int getPairFailureThreshold() {
        return pairFailureThreshold;
    }

    public void setPairFailureThreshold(int pairFailureThreshold) {
        this.pairFailureThreshold = pairFailureThreshold;
    }

    public int getAddressRequestThreshold() {
        return addressRequestThreshold;
    }

    public void setAddressRequestThreshold(int addressRequestThreshold) {
        this.addressRequestThreshold = addressRequestThreshold;
    }

    public int getFailureWindowSeconds() {
        return failureWindowSeconds;
    }

    public void setFailureWindowSeconds(int failureWindowSeconds) {
        this.failureWindowSeconds = failureWindowSeconds;
    }

    public int getBaseDelaySeconds() {
        return baseDelaySeconds;
    }

    public void setBaseDelaySeconds(int baseDelaySeconds) {
        this.baseDelaySeconds = baseDelaySeconds;
    }

    public int getMaximumDelaySeconds() {
        return maximumDelaySeconds;
    }

    public void setMaximumDelaySeconds(int maximumDelaySeconds) {
        this.maximumDelaySeconds = maximumDelaySeconds;
    }
}
