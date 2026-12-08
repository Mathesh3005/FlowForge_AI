package com.flowforge.backend.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "step_attempts")
public class StepAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "step_execution_id", nullable = false, updatable = false)
    private UUID stepExecutionId;

    @Column(name = "attempt_number", nullable = false, updatable = false)
    private int attemptNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StepAttemptStatus status;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "error_code", length = 100)
    private String errorCode;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "error_details", columnDefinition = "jsonb")
    private Map<String, Object> errorDetails;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_summary", columnDefinition = "jsonb")
    private Map<String, Object> resultSummary;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected StepAttempt() {
    }

    public StepAttempt(UUID tenantId, UUID stepExecutionId, int attemptNumber, Instant startedAt) {
        this.tenantId = tenantId;
        this.stepExecutionId = stepExecutionId;
        this.attemptNumber = attemptNumber;
        this.startedAt = startedAt;
        this.status = StepAttemptStatus.RUNNING;
    }

    @PrePersist
    protected void onCreate() { createdAt = createdAt == null ? Instant.now() : createdAt; }

    public void succeed(Map<String, Object> result, Instant now) {
        requireRunning();
        status = StepAttemptStatus.SUCCEEDED;
        resultSummary = result == null ? Map.of() : Map.copyOf(result);
        finishedAt = now;
    }

    public void fail(String code, String message, Instant now) {
        fail(code, message, WorkflowFailureClassification.classify(code, false), false, now);
    }

    public void fail(String code, String message, WorkflowFailureCategory failureCategory, boolean retryable,
                     Instant now) {
        requireRunning();
        status = StepAttemptStatus.FAILED;
        errorCode = WorkflowFailureClassification.safeErrorCode(code);
        errorDetails = Map.of("message", WorkflowFailureClassification.sanitizeMessage(message),
                "failureCategory", failureCategory.name(), "retryable", retryable);
        finishedAt = now;
    }

    public void timeOut(Instant now) {
        timeOut(true, now);
    }

    public void timeOut(boolean retryable, Instant now) {
        requireRunning();
        status = StepAttemptStatus.TIMED_OUT;
        errorCode = "LEASE_EXPIRED";
        errorDetails = Map.of("message", "The worker lease expired before completion.",
                "failureCategory", WorkflowFailureCategory.TIMEOUT.name(), "retryable", retryable);
        finishedAt = now;
    }

    public void cancel(Instant now) {
        requireRunning();
        status = StepAttemptStatus.CANCELLED;
        errorCode = "WORKFLOW_CANCELLED";
        errorDetails = Map.of("message", "The workflow instance was cancelled.");
        finishedAt = now;
    }

    private void requireRunning() {
        if (status != StepAttemptStatus.RUNNING) throw new IllegalStateException("Only running attempts can finish.");
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getStepExecutionId() { return stepExecutionId; }
    public int getAttemptNumber() { return attemptNumber; }
    public StepAttemptStatus getStatus() { return status; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public String getErrorCode() { return errorCode; }
    public Map<String, Object> getErrorDetails() { return errorDetails; }
    public Map<String, Object> getResultSummary() { return resultSummary; }
    public Instant getCreatedAt() { return createdAt; }
}
