package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.ApprovalTaskStatus;

import java.time.Instant;
import java.util.UUID;

public record ApprovalTaskResponse(UUID id, UUID tenantId, UUID workflowInstanceId, UUID stepExecutionId,
                                   UUID workflowDefinitionId, UUID workflowVersionId,
                                   UUID requestedByMembershipId, UUID assignedToMembershipId,
                                   String assignedRoleCode, ApprovalTaskStatus status, Instant dueAt,
                                   Instant createdAt, Instant decidedAt) {
}
