package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;

import java.time.Instant;
import java.util.UUID;

public record WorkflowInstanceSummaryResponse(UUID id, UUID tenantId, UUID workflowId, UUID workflowVersionId,
                                              UUID requestedByMembershipId, WorkflowInstanceStatus status,
                                              Instant startedAt, Instant completedAt, Instant createdAt,
                                              Instant updatedAt) {
}
