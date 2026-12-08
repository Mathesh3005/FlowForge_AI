package com.flowforge.backend.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WorkflowAiFailureExplanationRequest(
        @NotBlank @Size(max = 2_000) String question) {
}
