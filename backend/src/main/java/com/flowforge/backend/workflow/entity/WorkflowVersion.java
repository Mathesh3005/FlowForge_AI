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
@Table(name = "workflow_versions")
public class WorkflowVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "workflow_definition_id", nullable = false)
    private UUID workflowDefinitionId;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WorkflowVersionStatus status;

    @Column(name = "trigger_type", nullable = false, length = 40)
    private String triggerType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "input_schema", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> inputSchema;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "definition_metadata", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> definitionMetadata;

    @Column(name = "created_by_membership_id", nullable = false)
    private UUID createdByMembershipId;

    @Column(name = "published_by_membership_id")
    private UUID publishedByMembershipId;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WorkflowVersion() {
    }

    public WorkflowVersion(UUID tenantId, UUID workflowDefinitionId, int versionNumber,
                           UUID createdByMembershipId, String triggerType,
                           Map<String, Object> inputSchema, Map<String, Object> definitionMetadata) {
        this.tenantId = tenantId;
        this.workflowDefinitionId = workflowDefinitionId;
        this.versionNumber = versionNumber;
        this.createdByMembershipId = createdByMembershipId;
        this.triggerType = triggerType;
        this.inputSchema = inputSchema;
        this.definitionMetadata = definitionMetadata;
        this.status = WorkflowVersionStatus.DRAFT;
    }

    @PrePersist
    protected void onCreate() {
        createdAt = createdAt == null ? Instant.now() : createdAt;
    }

    public void updateDefinition(String triggerType, Map<String, Object> inputSchema,
                                 Map<String, Object> definitionMetadata) {
        requireDraft();
        this.triggerType = triggerType;
        this.inputSchema = inputSchema;
        this.definitionMetadata = definitionMetadata;
    }

    public void publish(UUID publisherMembershipId) {
        requireDraft();
        this.status = WorkflowVersionStatus.PUBLISHED;
        this.publishedByMembershipId = publisherMembershipId;
        this.publishedAt = Instant.now();
    }

    public void retire() {
        if (status == WorkflowVersionStatus.RETIRED) {
            return;
        }
        this.status = WorkflowVersionStatus.RETIRED;
    }

    private void requireDraft() {
        if (status != WorkflowVersionStatus.DRAFT) {
            throw new IllegalStateException("Only draft workflow versions are mutable.");
        }
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getWorkflowDefinitionId() { return workflowDefinitionId; }
    public int getVersionNumber() { return versionNumber; }
    public WorkflowVersionStatus getStatus() { return status; }
    public String getTriggerType() { return triggerType; }
    public Map<String, Object> getInputSchema() { return inputSchema; }
    public Map<String, Object> getDefinitionMetadata() { return definitionMetadata; }
    public UUID getCreatedByMembershipId() { return createdByMembershipId; }
    public UUID getPublishedByMembershipId() { return publishedByMembershipId; }
    public Instant getPublishedAt() { return publishedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
