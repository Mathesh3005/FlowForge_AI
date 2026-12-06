package com.flowforge.backend.workflow.dto;

public record WorkflowValidationIssue(String code, String path, String message) {
}
