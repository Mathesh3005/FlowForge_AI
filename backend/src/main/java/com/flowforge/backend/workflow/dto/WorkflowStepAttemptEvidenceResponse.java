package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.StepAttemptStatus;
import com.flowforge.backend.workflow.entity.WorkflowFailureCategory;

import java.time.Instant;
import java.util.UUID;

public record WorkflowStepAttemptEvidenceResponse(UUID evidenceId, int attemptNumber, StepAttemptStatus status,
                                                   String errorCode, WorkflowFailureCategory failureCategory,
                                                   Boolean retryable, String errorMessage, Instant startedAt,
                                                   Instant finishedAt) {
}
