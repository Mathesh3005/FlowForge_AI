package com.flowforge.backend.workflow;

import com.flowforge.backend.workflow.entity.StepExecution;
import com.flowforge.backend.workflow.entity.StepExecutionStatus;
import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkflowRuntimeStateTest {

    @Test
    void workflowInstanceRejectsInvalidStateTransitions() {
        WorkflowInstance instance = new WorkflowInstance(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), Map.of("request", "value"), "request-1");

        assertThrows(IllegalStateException.class, () -> instance.complete(Map.of(), Instant.now()));
        instance.start(Instant.now());
        instance.waitForApproval();
        assertThrows(IllegalStateException.class, () -> instance.complete(Map.of(), Instant.now()));
        instance.resumeAfterApproval();
        instance.complete(Map.of("result", "ok"), Instant.now());

        assertEquals(WorkflowInstanceStatus.COMPLETED, instance.getStatus());
        assertThrows(IllegalStateException.class, () -> instance.cancel(Instant.now()));
    }

    @Test
    void stepExecutionRequiresCurrentUnexpiredLeaseToFinalize() {
        Instant now = Instant.now();
        StepExecution execution = new StepExecution(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), Map.of("value", true));
        UUID claim = UUID.randomUUID();
        execution.claim(claim, now, now.plusSeconds(60));

        assertThrows(IllegalStateException.class,
                () -> execution.succeed(UUID.randomUUID(), Map.of(), now.plusSeconds(1)));
        assertThrows(IllegalStateException.class,
                () -> execution.succeed(claim, Map.of(), now.plusSeconds(60)));
        execution.succeed(claim, Map.of("ok", true), now.plusSeconds(1));

        assertEquals(StepExecutionStatus.SUCCEEDED, execution.getStatus());
        assertEquals(1, execution.getAttemptCount());
        assertThrows(IllegalStateException.class, () -> execution.claim(UUID.randomUUID(), now, now.plusSeconds(60)));
    }

    @Test
    void expiredLeaseCanBeRecoveredButStaleClaimCannotFinalize() {
        Instant now = Instant.now();
        StepExecution execution = new StepExecution(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), Map.of());
        UUID oldToken = UUID.randomUUID();
        execution.claim(oldToken, now, now.plusSeconds(1));
        execution.recoverExpiredLease(now.plusSeconds(2), now.plusSeconds(2));

        UUID newToken = UUID.randomUUID();
        execution.claim(newToken, now.plusSeconds(2), now.plusSeconds(30));
        assertThrows(IllegalStateException.class,
                () -> execution.succeed(oldToken, Map.of(), now.plusSeconds(3)));
        execution.succeed(newToken, Map.of(), now.plusSeconds(3));
        assertEquals(2, execution.getAttemptCount());
    }
}
