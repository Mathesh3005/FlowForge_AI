package com.flowforge.backend.workflow.service;

import com.flowforge.backend.workflow.entity.WorkflowStepType;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public record WorkflowExecutionClaim(UUID tenantId, UUID instanceId, UUID executionId, UUID versionId,
                                     UUID stepId, WorkflowStepType stepType, Map<String, Object> configuration,
                                     Map<String, Object> contextData, UUID leaseToken, int attemptNumber) {
    public WorkflowExecutionClaim {
        configuration = immutableObject(configuration);
        contextData = immutableObject(contextData);
    }

    private static Map<String, Object> immutableObject(Map<String, Object> value) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(value));
    }
}
