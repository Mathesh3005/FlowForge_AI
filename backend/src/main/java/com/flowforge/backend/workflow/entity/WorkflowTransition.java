package com.flowforge.backend.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "workflow_transitions")
public class WorkflowTransition {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "workflow_version_id", nullable = false)
    private UUID workflowVersionId;

    @Column(name = "source_step_id", nullable = false)
    private UUID sourceStepId;

    @Column(name = "target_step_id", nullable = false)
    private UUID targetStepId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "condition_expression", columnDefinition = "jsonb")
    private Map<String, Object> conditionExpression;

    @Column(nullable = false)
    private int priority;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WorkflowTransition() {
    }

    public WorkflowTransition(UUID tenantId, UUID workflowVersionId, UUID sourceStepId, UUID targetStepId,
                              Map<String, Object> conditionExpression, int priority) {
        this.tenantId = tenantId;
        this.workflowVersionId = workflowVersionId;
        this.sourceStepId = sourceStepId;
        this.targetStepId = targetStepId;
        this.conditionExpression = conditionExpression;
        this.priority = priority;
    }

    @PrePersist
    protected void onCreate() {
        createdAt = createdAt == null ? Instant.now() : createdAt;
    }

    public void update(UUID sourceStepId, UUID targetStepId, Map<String, Object> conditionExpression, int priority) {
        this.sourceStepId = sourceStepId;
        this.targetStepId = targetStepId;
        this.conditionExpression = conditionExpression;
        this.priority = priority;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getWorkflowVersionId() { return workflowVersionId; }
    public UUID getSourceStepId() { return sourceStepId; }
    public UUID getTargetStepId() { return targetStepId; }
    public Map<String, Object> getConditionExpression() { return conditionExpression; }
    public int getPriority() { return priority; }
    public Instant getCreatedAt() { return createdAt; }
}
