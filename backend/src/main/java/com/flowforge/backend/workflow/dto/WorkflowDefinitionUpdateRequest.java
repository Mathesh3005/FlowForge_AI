package com.flowforge.backend.workflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

public record WorkflowDefinitionUpdateRequest(
        @NotBlank @Size(max = 40) String triggerType,
        @NotNull Map<String, Object> inputSchema,
        @NotNull Map<String, Object> definitionMetadata,
        @NotNull @Size(max = 500) List<@Valid WorkflowStepDefinitionRequest> steps,
        @NotNull @Size(max = 1000) List<@Valid WorkflowTransitionDefinitionRequest> transitions
) {
}
