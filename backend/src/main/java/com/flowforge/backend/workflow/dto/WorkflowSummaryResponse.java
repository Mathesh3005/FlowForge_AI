package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.WorkflowStatus;

import java.time.Instant;
import java.util.UUID;

public record WorkflowSummaryResponse(UUID id, UUID tenantId, String name, String description, WorkflowStatus status,
                                      UUID currentPublishedVersionId, int latestVersionNumber,
                                      Instant createdAt, Instant updatedAt) {
}
