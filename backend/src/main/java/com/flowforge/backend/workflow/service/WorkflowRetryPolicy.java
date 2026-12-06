package com.flowforge.backend.workflow.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class WorkflowRetryPolicy {

    private final int maxAttempts;
    private final long initialDelaySeconds;
    private final long maximumDelaySeconds;

    public WorkflowRetryPolicy(@Value("${flowforge.workflow.retry.max-attempts:3}") int maxAttempts,
                               @Value("${flowforge.workflow.retry.initial-delay-seconds:5}") long initialDelaySeconds,
                               @Value("${flowforge.workflow.retry.maximum-delay-seconds:60}") long maximumDelaySeconds) {
        this.maxAttempts = Math.max(1, maxAttempts);
        this.initialDelaySeconds = Math.max(0, initialDelaySeconds);
        this.maximumDelaySeconds = Math.max(this.initialDelaySeconds, maximumDelaySeconds);
    }

    public int maxAttempts() { return maxAttempts; }

    public Instant nextAvailableAt(int failedAttempt, Instant now) {
        long delay = initialDelaySeconds;
        for (int attempt = 1; attempt < failedAttempt && delay < maximumDelaySeconds; attempt++) {
            delay = Math.min(maximumDelaySeconds, delay * 2);
        }
        return now.plusSeconds(delay);
    }
}
