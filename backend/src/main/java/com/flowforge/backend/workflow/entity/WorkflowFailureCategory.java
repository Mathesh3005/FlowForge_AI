package com.flowforge.backend.workflow.entity;

public enum WorkflowFailureCategory {
    APPLICATION_ERROR,
    INFRASTRUCTURE_ERROR,
    TIMEOUT,
    RETRY_EXHAUSTED,
    APPROVAL_REJECTED,
    UNKNOWN
}
