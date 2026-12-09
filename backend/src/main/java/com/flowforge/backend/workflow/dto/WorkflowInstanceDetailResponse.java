package com.flowforge.backend.workflow.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public record WorkflowInstanceDetailResponse(UUID id, UUID tenantId, UUID workflowId, UUID workflowVersionId,
                                             UUID requestedByMembershipId, WorkflowInstanceStatus status,
                                             @JsonInclude(JsonInclude.Include.NON_NULL)
                                             Map<String, Object> inputData,
                                             @JsonInclude(JsonInclude.Include.NON_NULL)
                                             Map<String, Object> contextData,
                                             @JsonInclude(JsonInclude.Include.NON_NULL)
                                             Map<String, Object> outputData, UUID correlationId,
                                             Instant startedAt, Instant completedAt, Instant createdAt,
                                             Instant updatedAt) {
    public WorkflowInstanceDetailResponse {
        inputData = inputData == null ? null : immutableObject(inputData);
        contextData = contextData == null ? null : immutableObject(contextData);
        outputData = outputData == null ? null : immutableObject(outputData);
    }

    private static Map<String, Object> immutableObject(Map<String, Object> value) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(value));
    }
}
