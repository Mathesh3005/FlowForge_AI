package com.flowforge.backend.workflow.dto;

import jakarta.validation.constraints.NotNull;

import java.util.Map;
import java.util.UUID;

public record WorkflowTransitionRequest(
        @NotNull UUID sourceStepId,
        @NotNull UUID targetStepId,
        Map<String, Object> condition,
        int priority
) {
}
