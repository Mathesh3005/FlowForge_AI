package com.flowforge.backend.membership.repository;

import com.flowforge.backend.membership.entity.MembershipStatus;

import java.util.UUID;

public interface CurrentUserMembershipProjection {

    UUID getMembershipId();

    UUID getTenantId();

    String getTenantName();

    MembershipStatus getStatus();
}