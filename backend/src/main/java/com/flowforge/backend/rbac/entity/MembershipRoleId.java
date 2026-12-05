package com.flowforge.backend.rbac.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class MembershipRoleId implements Serializable {
    private UUID membershipId;
    private UUID roleId;

    public MembershipRoleId() {
    }

    public MembershipRoleId(UUID membershipId, UUID roleId) {
        this.membershipId = membershipId;
        this.roleId = roleId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof MembershipRoleId that)) return false;
        return Objects.equals(membershipId, that.membershipId) && Objects.equals(roleId, that.roleId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(membershipId, roleId);
    }
}
