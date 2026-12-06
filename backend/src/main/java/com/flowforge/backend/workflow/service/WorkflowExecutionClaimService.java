package com.flowforge.backend.workflow.service;

import com.flowforge.backend.workflow.entity.StepAttempt;
import com.flowforge.backend.workflow.entity.StepExecution;
import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;
import com.flowforge.backend.workflow.entity.WorkflowStep;
import com.flowforge.backend.workflow.repository.StepAttemptRepository;
import com.flowforge.backend.workflow.repository.StepExecutionRepository;
import com.flowforge.backend.workflow.repository.WorkflowInstanceRepository;
import com.flowforge.backend.workflow.repository.WorkflowStepRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class WorkflowExecutionClaimService {

    private final StepExecutionRepository stepExecutionRepository;
    private final StepAttemptRepository stepAttemptRepository;
    private final WorkflowInstanceRepository workflowInstanceRepository;
    private final WorkflowStepRepository workflowStepRepository;
    private final long leaseSeconds;

    public WorkflowExecutionClaimService(StepExecutionRepository stepExecutionRepository,
                                         StepAttemptRepository stepAttemptRepository,
                                         WorkflowInstanceRepository workflowInstanceRepository,
                                         WorkflowStepRepository workflowStepRepository,
                                         @Value("${flowforge.workflow.dispatcher.lease-seconds:30}") long leaseSeconds) {
        this.stepExecutionRepository = stepExecutionRepository;
        this.stepAttemptRepository = stepAttemptRepository;
        this.workflowInstanceRepository = workflowInstanceRepository;
        this.workflowStepRepository = workflowStepRepository;
        this.leaseSeconds = Math.max(1, leaseSeconds);
    }

    @Transactional
    public Optional<WorkflowExecutionClaim> claimNext() {
        Optional<UUID> candidate = stepExecutionRepository.lockNextEligibleExecutionId();
        if (candidate.isEmpty()) return Optional.empty();

        StepExecution execution = stepExecutionRepository.findById(candidate.get())
                .orElseThrow(() -> new WorkflowExecutionException("STEP_EXECUTION_NOT_FOUND",
                        "The eligible step execution no longer exists."));
        WorkflowInstance instance = workflowInstanceRepository
                .findByTenantIdAndId(execution.getTenantId(), execution.getWorkflowInstanceId())
                .orElseThrow(() -> new WorkflowExecutionException("WORKFLOW_INSTANCE_NOT_FOUND",
                        "The workflow instance no longer exists."));
        if (instance.getStatus() != WorkflowInstanceStatus.RUNNING) return Optional.empty();

        WorkflowStep step = workflowStepRepository.findByTenantIdAndWorkflowVersionIdAndId(execution.getTenantId(),
                        execution.getWorkflowVersionId(), execution.getWorkflowStepId())
                .orElseThrow(() -> new WorkflowExecutionException("WORKFLOW_STEP_NOT_FOUND",
                        "The pinned workflow step no longer exists."));
        Instant now = Instant.now();
        UUID leaseToken = UUID.randomUUID();
        execution.claim(leaseToken, now, now.plusSeconds(leaseSeconds));
        stepExecutionRepository.save(execution);

        int attemptNumber = execution.getAttemptCount();
        stepAttemptRepository.save(new StepAttempt(execution.getTenantId(), execution.getId(), attemptNumber, now));
        return Optional.of(new WorkflowExecutionClaim(execution.getTenantId(), instance.getId(), execution.getId(),
                execution.getWorkflowVersionId(), step.getId(), step.getType(), step.getConfiguration(),
                instance.getContextData(), leaseToken, attemptNumber));
    }
}
