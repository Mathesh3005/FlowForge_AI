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

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "approval_decisions")
public class ApprovalDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "approval_task_id", nullable = false, updatable = false)
    private UUID approvalTaskId;

    @Column(name = "decided_by_membership_id", nullable = false, updatable = false)
    private UUID decidedByMembershipId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private ApprovalDecisionType decision;

    @Column(columnDefinition = "text", updatable = false)
    private String comment;

    @Column(name = "decided_at", nullable = false, updatable = false)
    private Instant decidedAt;

    protected ApprovalDecision() {
    }

    public ApprovalDecision(UUID tenantId, UUID approvalTaskId, UUID decidedByMembershipId,
                            ApprovalDecisionType decision, String comment, Instant decidedAt) {
        this.tenantId = tenantId;
        this.approvalTaskId = approvalTaskId;
        this.decidedByMembershipId = decidedByMembershipId;
        this.decision = decision;
        this.comment = comment;
        this.decidedAt = decidedAt;
    }

    @PrePersist
    protected void onCreate() { decidedAt = decidedAt == null ? Instant.now() : decidedAt; }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getApprovalTaskId() { return approvalTaskId; }
    public UUID getDecidedByMembershipId() { return decidedByMembershipId; }
    public ApprovalDecisionType getDecision() { return decision; }
    public String getComment() { return comment; }
    public Instant getDecidedAt() { return decidedAt; }
}
