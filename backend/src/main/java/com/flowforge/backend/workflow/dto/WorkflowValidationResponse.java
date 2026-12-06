package com.flowforge.backend.workflow.dto;

import java.util.List;

public record WorkflowValidationResponse(boolean valid, List<WorkflowValidationIssue> issues) {
    public WorkflowValidationResponse {
        issues = List.copyOf(issues);
    }
}
