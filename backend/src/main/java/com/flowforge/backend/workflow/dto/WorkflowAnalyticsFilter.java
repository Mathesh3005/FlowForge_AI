package com.flowforge.backend.workflow.dto;

import java.time.Instant;
import java.util.UUID;

public record WorkflowAnalyticsFilter(Instant from, Instant to, UUID versionId, Integer page, Integer size) {
}
