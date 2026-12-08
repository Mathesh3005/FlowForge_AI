package com.flowforge.backend.workflow.service;

import com.flowforge.backend.workflow.entity.StepAttempt;
import com.flowforge.backend.workflow.entity.StepExecution;
import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;
import com.flowforge.backend.workflow.repository.StepAttemptRepository;
import com.flowforge.backend.workflow.repository.StepExecutionRepository;
import com.flowforge.backend.workflow.repository.WorkflowInstanceRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class WorkflowExecutionRecoveryService {

    private final StepExecutionRepository stepExecutionRepository;
    private final StepAttemptRepository stepAttemptRepository;
    private final WorkflowInstanceRepository workflowInstanceRepository;
    private final WorkflowRetryPolicy retryPolicy;

    public WorkflowExecutionRecoveryService(StepExecutionRepository stepExecutionRepository,
                                            StepAttemptRepository stepAttemptRepository,
                                            WorkflowInstanceRepository workflowInstanceRepository,
                                            WorkflowRetryPolicy retryPolicy) {
        this.stepExecutionRepository = stepExecutionRepository;
        this.stepAttemptRepository = stepAttemptRepository;
        this.workflowInstanceRepository = workflowInstanceRepository;
        this.retryPolicy = retryPolicy;
    }

    @Scheduled(fixedDelayString = "${flowforge.workflow.recovery.fixed-delay-ms:10000}")
    @Transactional
    public int recoverExpiredLeases() {
        List<UUID> executionIds = stepExecutionRepository.findExpiredLeaseExecutionIds();
        int recovered = 0;
        for (UUID executionId : executionIds) {
            StepExecution candidate = stepExecutionRepository.findById(executionId).orElse(null);
            if (candidate == null) continue;

            WorkflowInstance instance = workflowInstanceRepository.findForUpdate(candidate.getTenantId(),
                    candidate.getWorkflowInstanceId()).orElse(null);
            StepExecution execution = stepExecutionRepository.findForUpdate(candidate.getTenantId(), executionId)
                    .orElse(null);
            Instant now = Instant.now();
            if (instance == null || instance.getStatus() != WorkflowInstanceStatus.RUNNING || execution == null
                    || execution.getLeaseExpiresAt() == null
                    || execution.getLeaseExpiresAt().isAfter(now)) continue;

            StepAttempt attempt = stepAttemptRepository.findByTenantIdAndStepExecutionIdAndAttemptNumber(
                            execution.getTenantId(), execution.getId(), execution.getAttemptCount())
                    .orElse(null);
            if (attempt == null) continue;
            attempt.timeOut(execution.getAttemptCount() < retryPolicy.maxAttempts(), now);
            if (execution.getAttemptCount() >= retryPolicy.maxAttempts()) {
                execution.failExpiredLease(now);
                instance.fail(now);
            } else {
                execution.recoverExpiredLease(retryPolicy.nextAvailableAt(execution.getAttemptCount(), now), now);
            }
            recovered++;
        }
        return recovered;
    }
}
