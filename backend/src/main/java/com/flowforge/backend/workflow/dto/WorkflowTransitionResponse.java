package com.flowforge.backend.workflow.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record WorkflowTransitionResponse(UUID id, UUID sourceStepId, String sourceStepKey,
                                         UUID targetStepId, String targetStepKey,
                                         Map<String, Object> condition, int priority, Instant createdAt) {
}
