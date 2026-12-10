package com.flowforge.backend.identity.dto;

import java.util.List;
import java.util.UUID;

public record CurrentUserResponse(
        UUID id,
        String displayName,
        String email,
        List<MembershipSummary> memberships,
        boolean membershipsTruncated
) {
    public CurrentUserResponse {
        memberships = List.copyOf(memberships);
    }

    public record MembershipSummary(
            UUID tenantId,
            String tenantName,
            UUID membershipId,
            String status,
            List<String> roles,
            List<String> permissions
    ) {
        public MembershipSummary {
            roles = List.copyOf(roles);
            permissions = List.copyOf(permissions);
        }
    }
}
