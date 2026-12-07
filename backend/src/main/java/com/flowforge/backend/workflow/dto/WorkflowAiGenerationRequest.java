package com.flowforge.backend.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record WorkflowAiGenerationRequest(
        @NotBlank @Size(max = 20_000) String prompt,
        @Size(max = 80) @Pattern(regexp = "[A-Z][A-Z0-9_]*") String approvalRoleCode
) {
}
