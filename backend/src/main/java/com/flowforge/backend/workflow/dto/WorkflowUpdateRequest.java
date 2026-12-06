package com.flowforge.backend.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WorkflowUpdateRequest(
        @NotBlank @Size(max = 180) String name,
        @Size(max = 4000) String description
) {
}
