package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.ApprovalDecisionType;

import java.time.Instant;
import java.util.UUID;

public record ApprovalDecisionResponse(UUID id, UUID approvalTaskId, UUID decidedByMembershipId,
                                       ApprovalDecisionType decision, String comment, Instant decidedAt) {
}
