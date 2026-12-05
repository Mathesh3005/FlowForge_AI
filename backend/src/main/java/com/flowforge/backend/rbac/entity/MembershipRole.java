package com.flowforge.backend.rbac.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "membership_roles")
@IdClass(MembershipRoleId.class)
public class MembershipRole {

    @Id
    @Column(name = "membership_id", nullable = false)
    private UUID membershipId;

    @Id
    @Column(name = "role_id", nullable = false)
    private UUID roleId;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt;

    @Column(name = "assigned_by_membership_id")
    private UUID assignedByMembershipId;

    protected MembershipRole() {
    }

    public MembershipRole(UUID tenantId, UUID membershipId, UUID roleId, UUID assignedByMembershipId) {
        this.tenantId = tenantId;
        this.membershipId = membershipId;
        this.roleId = roleId;
        this.assignedByMembershipId = assignedByMembershipId;
    }

    @PrePersist
    protected void onCreate() {
        assignedAt = assignedAt == null ? Instant.now() : assignedAt;
    }

    public UUID getMembershipId() { return membershipId; }
    public UUID getRoleId() { return roleId; }
    public UUID getTenantId() { return tenantId; }
    public UUID getAssignedByMembershipId() { return assignedByMembershipId; }
}
