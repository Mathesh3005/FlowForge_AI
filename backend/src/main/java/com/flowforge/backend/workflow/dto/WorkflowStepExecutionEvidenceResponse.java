package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.StepExecutionStatus;
import com.flowforge.backend.workflow.entity.WorkflowFailureCategory;
import com.flowforge.backend.workflow.entity.WorkflowStepType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkflowStepExecutionEvidenceResponse(UUID evidenceId, String stepKey, String stepName,
                                                     WorkflowStepType stepType,
                                                     StepExecutionStatus executionStatus, Instant startedAt,
                                                     Instant completedAt, int attemptCount, String errorCode,
                                                     WorkflowFailureCategory failureCategory, Boolean retryable,
                                                     String errorMessage,
                                                     List<WorkflowStepAttemptEvidenceResponse> attempts) {
    public WorkflowStepExecutionEvidenceResponse {
        attempts = List.copyOf(attempts);
    }
}
