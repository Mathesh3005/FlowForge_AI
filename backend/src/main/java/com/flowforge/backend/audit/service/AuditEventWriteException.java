package com.flowforge.backend.audit.service;

public class AuditEventWriteException extends RuntimeException {

    public AuditEventWriteException(Throwable cause) {
        super("The required audit event could not be persisted.", cause);
    }
}