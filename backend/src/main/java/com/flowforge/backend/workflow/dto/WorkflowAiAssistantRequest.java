package com.flowforge.backend.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record WorkflowAiAssistantRequest(@NotBlank @Size(max = 4_000) String question, UUID versionId) {
}
