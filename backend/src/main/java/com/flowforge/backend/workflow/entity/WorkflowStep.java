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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "workflow_steps")
public class WorkflowStep {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "workflow_version_id", nullable = false)
    private UUID workflowVersionId;

    @Column(name = "step_key", nullable = false, length = 100)
    private String stepKey;

    @Column(nullable = false, length = 160)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "step_type", nullable = false, length = 30)
    private WorkflowStepType type;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> configuration;

    @Column(name = "position_x", precision = 10, scale = 2)
    private BigDecimal positionX;

    @Column(name = "position_y", precision = 10, scale = 2)
    private BigDecimal positionY;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WorkflowStep() {
    }

    public WorkflowStep(UUID tenantId, UUID workflowVersionId, String stepKey, String name,
                        WorkflowStepType type, Map<String, Object> configuration,
                        BigDecimal positionX, BigDecimal positionY) {
        this.tenantId = tenantId;
        this.workflowVersionId = workflowVersionId;
        this.stepKey = stepKey;
        this.name = name;
        this.type = type;
        this.configuration = configuration;
        this.positionX = positionX;
        this.positionY = positionY;
    }

    @PrePersist
    protected void onCreate() {
        createdAt = createdAt == null ? Instant.now() : createdAt;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getWorkflowVersionId() { return workflowVersionId; }
    public String getStepKey() { return stepKey; }
    public String getName() { return name; }
    public WorkflowStepType getType() { return type; }
    public Map<String, Object> getConfiguration() { return configuration; }
    public BigDecimal getPositionX() { return positionX; }
    public BigDecimal getPositionY() { return positionY; }
    public Instant getCreatedAt() { return createdAt; }
}
