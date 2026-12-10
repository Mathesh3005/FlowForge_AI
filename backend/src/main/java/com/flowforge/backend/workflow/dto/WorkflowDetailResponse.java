package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.WorkflowStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkflowDetailResponse(UUID id, UUID tenantId, String name, String description, WorkflowStatus status,
                                      UUID currentPublishedVersionId, int latestVersionNumber,
                                      List<WorkflowVersionSummaryResponse> versions,
                                      boolean versionsTruncated,
                                      Instant createdAt, Instant updatedAt) {
    public WorkflowDetailResponse {
        versions = List.copyOf(versions);
    }
}
