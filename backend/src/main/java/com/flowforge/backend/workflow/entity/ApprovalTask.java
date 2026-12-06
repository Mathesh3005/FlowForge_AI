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

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "approval_tasks")
public class ApprovalTask {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "step_execution_id", nullable = false, updatable = false, unique = true)
    private UUID stepExecutionId;

    @Column(name = "assigned_to_membership_id")
    private UUID assignedToMembershipId;

    @Column(name = "assigned_role_code", length = 80)
    private String assignedRoleCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ApprovalTaskStatus status;

    @Column(name = "due_at")
    private Instant dueAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    protected ApprovalTask() {
    }

    public ApprovalTask(UUID tenantId, UUID stepExecutionId, UUID assignedToMembershipId,
                        String assignedRoleCode, Instant dueAt) {
        this.tenantId = tenantId;
        this.stepExecutionId = stepExecutionId;
        this.assignedToMembershipId = assignedToMembershipId;
        this.assignedRoleCode = assignedRoleCode;
        this.dueAt = dueAt;
        this.status = ApprovalTaskStatus.PENDING;
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        createdAt = createdAt == null ? now : createdAt;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() { updatedAt = Instant.now(); }

    public void decide(ApprovalDecisionType decision, Instant now) {
        if (status != ApprovalTaskStatus.PENDING) throw new IllegalStateException("Approval task is not pending.");
        status = decision == ApprovalDecisionType.APPROVED ? ApprovalTaskStatus.APPROVED : ApprovalTaskStatus.REJECTED;
        decidedAt = now;
    }

    public void cancel(Instant now) {
        if (status != ApprovalTaskStatus.PENDING) throw new IllegalStateException("Only pending tasks can be cancelled.");
        status = ApprovalTaskStatus.CANCELLED;
        decidedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getStepExecutionId() { return stepExecutionId; }
    public UUID getAssignedToMembershipId() { return assignedToMembershipId; }
    public String getAssignedRoleCode() { return assignedRoleCode; }
    public ApprovalTaskStatus getStatus() { return status; }
    public Instant getDueAt() { return dueAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getDecidedAt() { return decidedAt; }
}
