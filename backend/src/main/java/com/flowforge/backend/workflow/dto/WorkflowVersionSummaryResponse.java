package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.WorkflowVersionStatus;

import java.time.Instant;
import java.util.UUID;

public record WorkflowVersionSummaryResponse(UUID id, int versionNumber, WorkflowVersionStatus status,
                                             String triggerType, Instant publishedAt, Instant createdAt) {
}
