package com.flowforge.backend.workflow;

import com.flowforge.backend.workflow.entity.StepAttempt;
import com.flowforge.backend.workflow.entity.WorkflowFailureCategory;
import com.flowforge.backend.workflow.entity.WorkflowFailureClassification;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class WorkflowFailureClassificationTest {

    @Test
    void categorizesKnownFailureCodesWithoutChangingRetryability() {
        assertEquals(WorkflowFailureCategory.APPLICATION_ERROR,
                WorkflowFailureClassification.classify("APPROVER_NOT_FOUND", true));
        assertEquals(WorkflowFailureCategory.INFRASTRUCTURE_ERROR,
                WorkflowFailureClassification.classify("TEMPORARY_FAILURE", true));
        assertEquals(WorkflowFailureCategory.TIMEOUT,
                WorkflowFailureClassification.classify("LEASE_EXPIRED", false));
        assertEquals(WorkflowFailureCategory.RETRY_EXHAUSTED,
                WorkflowFailureClassification.classify("RETRY_EXHAUSTED", false));
        assertEquals(WorkflowFailureCategory.APPROVAL_REJECTED,
                WorkflowFailureClassification.classify("APPROVAL_REJECTED", false));
        assertEquals(WorkflowFailureCategory.UNKNOWN,
                WorkflowFailureClassification.classify(null, false));
    }

    @Test
    void persistsBoundedRedactedAttemptEvidenceAndClassification() {
        StepAttempt attempt = new StepAttempt(UUID.randomUUID(), UUID.randomUUID(), 1, Instant.now());
        String message = "Request failed for person@example.com, password=hunter2, " + "x".repeat(800);

        attempt.fail("APPROVER_NOT_FOUND", message, WorkflowFailureCategory.APPLICATION_ERROR, false, Instant.now());

        assertEquals("APPROVER_NOT_FOUND", attempt.getErrorCode());
        Map<String, Object> details = attempt.getErrorDetails();
        assertEquals(WorkflowFailureCategory.APPLICATION_ERROR.name(), details.get("failureCategory"));
        assertEquals(false, details.get("retryable"));
        String safeMessage = (String) details.get("message");
        assertFalse(safeMessage.contains("person@example.com"));
        assertFalse(safeMessage.contains("hunter2"));
        assertEquals(500, safeMessage.length());
    }
}
