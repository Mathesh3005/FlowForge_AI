package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.WorkflowStepType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record WorkflowStepResponse(UUID id, String stepKey, String name, WorkflowStepType type,
                                   Map<String, Object> configuration, BigDecimal positionX,
                                   BigDecimal positionY, Instant createdAt) {
}
