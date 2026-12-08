package com.flowforge.backend.workflow.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public record WorkflowAiOptimizationRequest(@Size(max = 2_000) String question, Instant from, Instant to,
                                            UUID versionId, @Min(0) @Max(20) Integer page,
                                            @Min(1) @Max(50) Integer size) {
}
