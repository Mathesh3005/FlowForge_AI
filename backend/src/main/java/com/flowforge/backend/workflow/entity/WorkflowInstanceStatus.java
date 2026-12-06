package com.flowforge.backend.workflow.entity;

public enum WorkflowInstanceStatus {
    PENDING,
    RUNNING,
    WAITING_FOR_APPROVAL,
    COMPLETED,
    FAILED,
    CANCELLED
}
