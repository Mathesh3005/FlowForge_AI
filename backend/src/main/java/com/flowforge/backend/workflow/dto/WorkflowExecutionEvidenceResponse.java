package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;

import java.util.List;
import java.util.UUID;

public record WorkflowExecutionEvidenceResponse(UUID instanceId, UUID workflowVersionId, int workflowVersionNumber,
                                                WorkflowInstanceStatus status,
                                                List<WorkflowStepExecutionEvidenceResponse> steps,
                                                boolean historyTruncated) {
    public WorkflowExecutionEvidenceResponse {
        steps = List.copyOf(steps);
    }
}
