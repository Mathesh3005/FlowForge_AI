package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.WorkflowVersionStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record WorkflowVersionResponse(UUID id, UUID workflowId, int versionNumber, WorkflowVersionStatus status,
                                      String triggerType, Map<String, Object> inputSchema,
                                      Map<String, Object> definitionMetadata,
                                      UUID createdByMembershipId, UUID publishedByMembershipId,
                                      Instant publishedAt, Instant createdAt,
                                      List<WorkflowStepResponse> steps,
                                      List<WorkflowTransitionResponse> transitions) {
    public WorkflowVersionResponse {
        steps = List.copyOf(steps);
        transitions = List.copyOf(transitions);
    }
}
