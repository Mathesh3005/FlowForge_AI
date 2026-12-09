package com.flowforge.backend.workflow.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "flowforge.ai-service.quotas")
public class AiRequestQuotaProperties {

    @Min(1) @Max(10_000)
    private int userRequestsPerWindow = 20;
    @Min(1) @Max(100_000)
    private int tenantRequestsPerWindow = 100;
    @Min(1) @Max(3_600)
    private int windowSeconds = 60;
    @Min(1) @Max(1_000)
    private int maxConcurrentPerUser = 2;
    @Min(1) @Max(10_000)
    private int maxConcurrentPerTenant = 10;
    @Min(30) @Max(900)
    private int leaseSeconds = 360;

    public int getUserRequestsPerWindow() {
        return userRequestsPerWindow;
    }

    public void setUserRequestsPerWindow(int userRequestsPerWindow) {
        this.userRequestsPerWindow = userRequestsPerWindow;
    }

    public int getTenantRequestsPerWindow() {
        return tenantRequestsPerWindow;
    }

    public void setTenantRequestsPerWindow(int tenantRequestsPerWindow) {
        this.tenantRequestsPerWindow = tenantRequestsPerWindow;
    }

    public int getWindowSeconds() {
        return windowSeconds;
    }

    public void setWindowSeconds(int windowSeconds) {
        this.windowSeconds = windowSeconds;
    }

    public int getMaxConcurrentPerUser() {
        return maxConcurrentPerUser;
    }

    public void setMaxConcurrentPerUser(int maxConcurrentPerUser) {
        this.maxConcurrentPerUser = maxConcurrentPerUser;
    }

    public int getMaxConcurrentPerTenant() {
        return maxConcurrentPerTenant;
    }

    public void setMaxConcurrentPerTenant(int maxConcurrentPerTenant) {
        this.maxConcurrentPerTenant = maxConcurrentPerTenant;
    }

    public int getLeaseSeconds() {
        return leaseSeconds;
    }

    public void setLeaseSeconds(int leaseSeconds) {
        this.leaseSeconds = leaseSeconds;
    }
}
