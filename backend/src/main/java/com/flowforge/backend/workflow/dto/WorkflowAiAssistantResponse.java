package com.flowforge.backend.workflow.dto;

import java.util.List;

public record WorkflowAiAssistantResponse(String answer, List<String> keyPoints,
                                          List<String> referencedStepKeys, List<String> limitations) {
    public WorkflowAiAssistantResponse {
        keyPoints = List.copyOf(keyPoints);
        referencedStepKeys = List.copyOf(referencedStepKeys);
        limitations = List.copyOf(limitations);
    }
}
