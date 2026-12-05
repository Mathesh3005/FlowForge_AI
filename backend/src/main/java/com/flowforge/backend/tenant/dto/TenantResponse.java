package com.flowforge.backend.tenant.dto;

import com.flowforge.backend.tenant.entity.TenantStatus;

import java.time.Instant;
import java.util.UUID;

public record TenantResponse(UUID id, String name, String slug, TenantStatus status,
                             Instant createdAt, Instant updatedAt) {
}
