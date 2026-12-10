package com.flowforge.backend.membership.repository;

import com.flowforge.backend.membership.entity.MembershipStatus;

import java.time.Instant;
import java.util.UUID;

public interface MembershipListProjection {

    UUID getId();

    UUID getTenantId();

    UUID getUserId();

    String getEmail();

    String getDisplayName();

    MembershipStatus getStatus();

    Instant getJoinedAt();

    Instant getCreatedAt();

    Instant getUpdatedAt();
}