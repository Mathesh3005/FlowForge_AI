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
@Table(name = "workflow_instances")
public class WorkflowInstance {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "workflow_definition_id", nullable = false, updatable = false)
    private UUID workflowDefinitionId;

    @Column(name = "workflow_version_id", nullable = false, updatable = false)
    private UUID workflowVersionId;

    @Column(name = "requested_by_membership_id", nullable = false, updatable = false)
    private UUID requestedByMembershipId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private WorkflowInstanceStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "input_data", nullable = false, columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> inputData;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "context_data", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> contextData;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "output_data", columnDefinition = "jsonb")
    private Map<String, Object> outputData;

    @Column(name = "idempotency_key", nullable = false, length = 160, updatable = false)
    private String idempotencyKey;

    @Column(name = "correlation_id", nullable = false, updatable = false)
    private UUID correlationId;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private long version;

    protected WorkflowInstance() {
    }

    public WorkflowInstance(UUID tenantId, UUID workflowDefinitionId, UUID workflowVersionId,
                            UUID requestedByMembershipId, Map<String, Object> inputData,
                            String idempotencyKey) {
        this.tenantId = tenantId;
        this.workflowDefinitionId = workflowDefinitionId;
        this.workflowVersionId = workflowVersionId;
        this.requestedByMembershipId = requestedByMembershipId;
        this.inputData = immutableObject(inputData);
        this.contextData = immutableObject(inputData);
        this.idempotencyKey = idempotencyKey;
        this.correlationId = UUID.randomUUID();
        this.status = WorkflowInstanceStatus.PENDING;
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        createdAt = createdAt == null ? now : createdAt;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }

    public void start(Instant now) {
        requireStatus(WorkflowInstanceStatus.PENDING);
        status = WorkflowInstanceStatus.RUNNING;
        startedAt = now;
    }

    public void waitForApproval() {
        requireStatus(WorkflowInstanceStatus.RUNNING);
        status = WorkflowInstanceStatus.WAITING_FOR_APPROVAL;
    }

    public void resumeAfterApproval() {
        requireStatus(WorkflowInstanceStatus.WAITING_FOR_APPROVAL);
        status = WorkflowInstanceStatus.RUNNING;
    }

    public void complete(Map<String, Object> output, Instant now) {
        requireStatus(WorkflowInstanceStatus.RUNNING);
        status = WorkflowInstanceStatus.COMPLETED;
        outputData = immutableObject(output == null ? Map.of() : output);
        completedAt = now;
    }

    public void fail(Instant now) {
        if (status != WorkflowInstanceStatus.RUNNING && status != WorkflowInstanceStatus.WAITING_FOR_APPROVAL) {
            throw new IllegalStateException("Only active workflow instances can fail.");
        }
        status = WorkflowInstanceStatus.FAILED;
        completedAt = now;
    }

    public void cancel(Instant now) {
        if (status != WorkflowInstanceStatus.PENDING && status != WorkflowInstanceStatus.RUNNING
                && status != WorkflowInstanceStatus.WAITING_FOR_APPROVAL) {
            throw new IllegalStateException("Only active workflow instances can be cancelled.");
        }
        status = WorkflowInstanceStatus.CANCELLED;
        completedAt = now;
    }

    public void updateContext(Map<String, Object> context) {
        if (status != WorkflowInstanceStatus.RUNNING) {
            throw new IllegalStateException("Workflow context can only change while an instance is running.");
        }
        contextData = immutableObject(context);
    }

    private void requireStatus(WorkflowInstanceStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("Invalid workflow instance state transition.");
        }
    }

    private static Map<String, Object> immutableObject(Map<String, Object> value) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(value));
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getWorkflowDefinitionId() { return workflowDefinitionId; }
    public UUID getWorkflowVersionId() { return workflowVersionId; }
    public UUID getRequestedByMembershipId() { return requestedByMembershipId; }
    public WorkflowInstanceStatus getStatus() { return status; }
    public Map<String, Object> getInputData() { return inputData; }
    public Map<String, Object> getContextData() { return contextData; }
    public Map<String, Object> getOutputData() { return outputData; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public UUID getCorrelationId() { return correlationId; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }
}
