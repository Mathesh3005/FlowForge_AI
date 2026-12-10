package com.flowforge.backend.audit.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditEventResponse(UUID id, UUID tenantId, UUID actorId, String actorType,
                                UUID actorMembershipId, String eventType, String targetType, UUID targetId,
                                Instant timestamp, Map<String, Object> metadata, UUID correlationId) {
    public AuditEventResponse {
        metadata = Map.copyOf(metadata);
    }
}