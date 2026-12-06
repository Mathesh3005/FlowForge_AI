package com.flowforge.backend.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "step_executions")
public class StepExecution {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "workflow_instance_id", nullable = false, updatable = false)
    private UUID workflowInstanceId;

    @Column(name = "workflow_version_id", nullable = false, updatable = false)
    private UUID workflowVersionId;

    @Column(name = "workflow_step_id", nullable = false, updatable = false)
    private UUID workflowStepId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StepExecutionStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "input_data", columnDefinition = "jsonb")
    private Map<String, Object> inputData;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "output_data", columnDefinition = "jsonb")
    private Map<String, Object> outputData;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "available_at")
    private Instant availableAt;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "lease_expires_at")
    private Instant leaseExpiresAt;

    @Column(name = "lease_token")
    private UUID leaseToken;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "error_code", length = 100)
    private String errorCode;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private long version;

    protected StepExecution() {
    }

    public StepExecution(UUID tenantId, UUID workflowInstanceId, UUID workflowVersionId,
                         UUID workflowStepId, Map<String, Object> inputData) {
        this.tenantId = tenantId;
        this.workflowInstanceId = workflowInstanceId;
        this.workflowVersionId = workflowVersionId;
        this.workflowStepId = workflowStepId;
        this.inputData = immutableObject(inputData == null ? Map.of() : inputData);
        this.status = StepExecutionStatus.READY;
        this.availableAt = Instant.now();
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        createdAt = createdAt == null ? now : createdAt;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() { updatedAt = Instant.now(); }

    public void claim(UUID token, Instant now, Instant expiresAt) {
        if (status != StepExecutionStatus.READY && status != StepExecutionStatus.PENDING) {
            throw new IllegalStateException("Only ready step executions can be claimed.");
        }
        status = StepExecutionStatus.RUNNING;
        attemptCount++;
        claimedAt = now;
        leaseExpiresAt = expiresAt;
        leaseToken = token;
        startedAt = startedAt == null ? now : startedAt;
        finishedAt = null;
        availableAt = null;
    }

    public void succeed(UUID token, Map<String, Object> output, Instant now) {
        requireClaim(token, now);
        status = StepExecutionStatus.SUCCEEDED;
        outputData = immutableObject(output == null ? Map.of() : output);
        finishedAt = now;
        clearLease();
        errorCode = null;
        errorMessage = null;
    }

    public void waitForApproval(UUID token, Instant now) {
        requireClaim(token, now);
        status = StepExecutionStatus.WAITING;
        finishedAt = now;
        clearLease();
    }

    public void approveAfterApproval(Map<String, Object> output, Instant now) {
        if (status != StepExecutionStatus.WAITING) {
            throw new IllegalStateException("Only a waiting approval step can be approved.");
        }
        status = StepExecutionStatus.SUCCEEDED;
        outputData = immutableObject(output == null ? Map.of() : output);
        finishedAt = now;
        errorCode = null;
        errorMessage = null;
    }

    public void rejectAfterApproval(Instant now) {
        if (status != StepExecutionStatus.WAITING) {
            throw new IllegalStateException("Only a waiting approval step can be rejected.");
        }
        status = StepExecutionStatus.FAILED;
        errorCode = "APPROVAL_REJECTED";
        errorMessage = "The approval task was rejected.";
        finishedAt = now;
    }

    public void retry(UUID token, String code, String message, Instant availableAt, Instant now) {
        requireClaim(token, now);
        status = StepExecutionStatus.READY;
        this.errorCode = code;
        this.errorMessage = safeMessage(message);
        this.availableAt = availableAt;
        clearLease();
    }

    public void fail(UUID token, String code, String message, Instant now) {
        requireClaim(token, now);
        status = StepExecutionStatus.FAILED;
        errorCode = code;
        errorMessage = safeMessage(message);
        finishedAt = now;
        clearLease();
    }

    public void cancel(Instant now) {
        if (status == StepExecutionStatus.SUCCEEDED || status == StepExecutionStatus.FAILED
                || status == StepExecutionStatus.SKIPPED || status == StepExecutionStatus.CANCELLED) {
            return;
        }
        status = StepExecutionStatus.CANCELLED;
        startedAt = startedAt == null ? now : startedAt;
        finishedAt = now;
        clearLease();
    }

    public void recoverExpiredLease(Instant availableAt, Instant now) {
        if (status != StepExecutionStatus.RUNNING || leaseExpiresAt == null || leaseExpiresAt.isAfter(now)) {
            throw new IllegalStateException("Only expired running steps can be recovered.");
        }
        status = StepExecutionStatus.READY;
        this.availableAt = availableAt;
        errorCode = "LEASE_EXPIRED";
        errorMessage = "The worker lease expired before completion.";
        clearLease();
    }

    public void failExpiredLease(Instant now) {
        if (status != StepExecutionStatus.RUNNING || leaseExpiresAt == null || leaseExpiresAt.isAfter(now)) {
            throw new IllegalStateException("Only expired running steps can be failed.");
        }
        status = StepExecutionStatus.FAILED;
        errorCode = "RETRY_EXHAUSTED";
        errorMessage = "The maximum number of execution attempts was reached.";
        finishedAt = now;
        clearLease();
    }

    private void requireClaim(UUID token, Instant now) {
        if (status != StepExecutionStatus.RUNNING || token == null || !token.equals(leaseToken)
                || leaseExpiresAt == null || !leaseExpiresAt.isAfter(now)) {
            throw new IllegalStateException("The step execution claim is no longer valid.");
        }
    }

    private void clearLease() {
        claimedAt = null;
        leaseExpiresAt = null;
        leaseToken = null;
    }

    private static String safeMessage(String message) {
        if (message == null || message.isBlank()) return "Step execution failed.";
        return message.length() <= 500 ? message : message.substring(0, 500);
    }

    private static Map<String, Object> immutableObject(Map<String, Object> value) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(value));
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getWorkflowInstanceId() { return workflowInstanceId; }
    public UUID getWorkflowVersionId() { return workflowVersionId; }
    public UUID getWorkflowStepId() { return workflowStepId; }
    public StepExecutionStatus getStatus() { return status; }
    public Map<String, Object> getInputData() { return inputData; }
    public Map<String, Object> getOutputData() { return outputData; }
    public int getAttemptCount() { return attemptCount; }
    public Instant getAvailableAt() { return availableAt; }
    public Instant getClaimedAt() { return claimedAt; }
    public Instant getLeaseExpiresAt() { return leaseExpiresAt; }
    public UUID getLeaseToken() { return leaseToken; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public String getErrorCode() { return errorCode; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }
}
