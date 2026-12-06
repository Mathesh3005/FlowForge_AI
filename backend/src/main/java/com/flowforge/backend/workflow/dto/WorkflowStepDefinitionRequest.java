package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.WorkflowStepType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Map;

public record WorkflowStepDefinitionRequest(
        @NotBlank @Size(max = 100) String stepKey,
        @NotBlank @Size(max = 160) String name,
        @NotNull WorkflowStepType type,
        @NotNull Map<String, Object> configuration,
        @Digits(integer = 8, fraction = 2) BigDecimal positionX,
        @Digits(integer = 8, fraction = 2) BigDecimal positionY
) {
}
