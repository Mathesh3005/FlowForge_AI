package com.flowforge.backend.workflow.entity;

public enum StepExecutionStatus {
    PENDING,
    READY,
    RUNNING,
    WAITING,
    SUCCEEDED,
    FAILED,
    SKIPPED,
    CANCELLED
}
