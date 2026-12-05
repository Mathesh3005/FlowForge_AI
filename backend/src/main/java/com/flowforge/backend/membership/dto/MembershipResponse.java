package com.flowforge.backend.membership.dto;

import com.flowforge.backend.membership.entity.MembershipStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record MembershipResponse(UUID id, UUID tenantId, UUID userId, String email, String displayName,
                                 MembershipStatus status, Instant joinedAt, List<String> roles,
                                 Instant createdAt, Instant updatedAt) {
    public MembershipResponse {
        roles = List.copyOf(roles);
    }
}
