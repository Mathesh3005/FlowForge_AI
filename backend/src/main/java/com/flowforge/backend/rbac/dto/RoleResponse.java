package com.flowforge.backend.rbac.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RoleResponse(UUID id, UUID tenantId, String code, String name, List<String> permissions,
                           Instant createdAt) {
    public RoleResponse {
        permissions = List.copyOf(permissions);
    }
}
