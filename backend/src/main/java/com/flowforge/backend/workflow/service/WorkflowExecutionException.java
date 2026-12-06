package com.flowforge.backend.workflow.service;

public class WorkflowExecutionException extends RuntimeException {

    private final String code;
    private final boolean retryable;

    public WorkflowExecutionException(String code, String message) {
        this(code, message, false);
    }

    public WorkflowExecutionException(String code, String message, boolean retryable) {
        super(message);
        this.code = code;
        this.retryable = retryable;
    }

    public String getCode() { return code; }
    public boolean isRetryable() { return retryable; }
}
