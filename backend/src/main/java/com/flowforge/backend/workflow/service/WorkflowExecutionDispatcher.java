package com.flowforge.backend.workflow.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class WorkflowExecutionDispatcher {

    private static final Logger LOGGER = LoggerFactory.getLogger(WorkflowExecutionDispatcher.class);
    private static final int MAX_STEPS_PER_POLL = 25;

    private final WorkflowExecutionClaimService claimService;
    private final WorkflowStepProcessor stepProcessor;
    private final WorkflowExecutionFinalizer finalizer;

    public WorkflowExecutionDispatcher(WorkflowExecutionClaimService claimService,
                                       WorkflowStepProcessor stepProcessor,
                                       WorkflowExecutionFinalizer finalizer) {
        this.claimService = claimService;
        this.stepProcessor = stepProcessor;
        this.finalizer = finalizer;
    }

    public boolean dispatchOne() {
        Optional<WorkflowExecutionClaim> claim = claimService.claimNext();
        if (claim.isEmpty()) return false;

        StepProcessingResult result;
        try {
            result = stepProcessor.process(claim.get());
        } catch (WorkflowExecutionException exception) {
            result = StepProcessingResult.failure(exception.getCode(), exception.getMessage(), exception.isRetryable());
        } catch (RuntimeException exception) {
            LOGGER.warn("Workflow step processing failed for execution {}.", claim.get().executionId());
            result = StepProcessingResult.failure("STEP_EXECUTION_FAILED", "The workflow step could not be completed.", true);
        }
        return finalizer.finalizeResult(claim.get(), result);
    }

    @Scheduled(fixedDelayString = "${flowforge.workflow.dispatcher.fixed-delay-ms:1000}")
    public void dispatchAvailable() {
        for (int i = 0; i < MAX_STEPS_PER_POLL; i++) {
            try {
                if (!dispatchOne()) return;
            } catch (RuntimeException exception) {
                LOGGER.warn("Workflow dispatcher poll failed: {}", exception.getClass().getSimpleName());
                return;
            }
        }
    }
}
