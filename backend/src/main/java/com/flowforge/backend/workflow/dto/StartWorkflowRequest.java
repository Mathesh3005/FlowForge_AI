package com.flowforge.backend.workflow.dto;

import jakarta.validation.constraints.NotNull;

import java.util.Map;
import java.util.UUID;

public record StartWorkflowRequest(@NotNull UUID workflowId, @NotNull Map<String, Object> inputData) {
}
