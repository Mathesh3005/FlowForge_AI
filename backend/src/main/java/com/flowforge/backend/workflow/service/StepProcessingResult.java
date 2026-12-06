package com.flowforge.backend.workflow.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public record StepProcessingResult(boolean successful, Map<String, Object> contextData,
                                   Map<String, Object> resultSummary, UUID nextStepId, boolean complete,
                                   String errorCode, String errorMessage, boolean retryable,
                                   boolean awaitingApproval, Map<String, Object> approvalConfiguration) {
    public StepProcessingResult {
        contextData = immutableObject(contextData);
        resultSummary = immutableObject(resultSummary);
        approvalConfiguration = immutableObject(approvalConfiguration);
    }

    public static StepProcessingResult success(Map<String, Object> contextData,
                                               Map<String, Object> resultSummary,
                                               UUID nextStepId, boolean complete) {
        return new StepProcessingResult(true, contextData, resultSummary, nextStepId, complete,
                null, null, false, false, Map.of());
    }

    public static StepProcessingResult awaitApproval(Map<String, Object> contextData,
                                                     Map<String, Object> configuration) {
        return new StepProcessingResult(true, contextData, Map.of("stepType", "APPROVAL"), null,
                false, null, null, false, true, configuration);
    }

    public static StepProcessingResult failure(String code, String message, boolean retryable) {
        return new StepProcessingResult(false, Map.of(), Map.of(), null, false, code, message, retryable,
                false, Map.of());
    }

    private static Map<String, Object> immutableObject(Map<String, Object> value) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(value == null ? Map.of() : value));
    }
}
