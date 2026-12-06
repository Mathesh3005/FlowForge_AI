package com.flowforge.backend.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record WorkflowTransitionDefinitionRequest(
        @NotBlank @Size(max = 100) String sourceStepKey,
        @NotBlank @Size(max = 100) String targetStepKey,
        Map<String, Object> condition,
        int priority
) {
}
