package com.flowforge.backend.workflow.service;

import com.flowforge.backend.workflow.entity.WorkflowStep;
import com.flowforge.backend.workflow.entity.WorkflowStepType;
import com.flowforge.backend.workflow.entity.WorkflowTransition;
import com.flowforge.backend.workflow.repository.WorkflowStepRepository;
import com.flowforge.backend.workflow.repository.WorkflowTransitionRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WorkflowStepProcessor {

    private final WorkflowStepRepository workflowStepRepository;
    private final WorkflowTransitionRepository workflowTransitionRepository;
    private final WorkflowConditionEvaluator conditionEvaluator;
    private final WorkflowTaskHandlerRegistry taskHandlerRegistry;

    public WorkflowStepProcessor(WorkflowStepRepository workflowStepRepository,
                                 WorkflowTransitionRepository workflowTransitionRepository,
                                 WorkflowConditionEvaluator conditionEvaluator,
                                 WorkflowTaskHandlerRegistry taskHandlerRegistry) {
        this.workflowStepRepository = workflowStepRepository;
        this.workflowTransitionRepository = workflowTransitionRepository;
        this.conditionEvaluator = conditionEvaluator;
        this.taskHandlerRegistry = taskHandlerRegistry;
    }

    public StepProcessingResult process(WorkflowExecutionClaim claim) {
        WorkflowStep step = workflowStepRepository.findByTenantIdAndWorkflowVersionIdAndId(claim.tenantId(),
                        claim.versionId(), claim.stepId())
                .orElseThrow(() -> new WorkflowExecutionException("WORKFLOW_STEP_NOT_FOUND",
                        "The pinned workflow step no longer exists."));
        if (step.getType() != claim.stepType()) {
            throw new WorkflowExecutionException("INVALID_STEP_TYPE", "The workflow step type changed unexpectedly.");
        }
        if (step.getType() == WorkflowStepType.END) {
            return StepProcessingResult.success(claim.contextData(), Map.of("stepType", "END"), null, true);
        }
        if (step.getType() == WorkflowStepType.APPROVAL) {
            return StepProcessingResult.awaitApproval(claim.contextData(), step.getConfiguration());
        }

        Map<String, Object> context = claim.contextData();
        Map<String, Object> resultSummary = Map.of("stepType", step.getType().name());
        if (step.getType() == WorkflowStepType.TASK) {
            context = taskHandlerRegistry.execute(step.getConfiguration(), context);
            resultSummary = Map.of("handler", "SET_CONTEXT_VALUE");
        }
        List<WorkflowTransition> transitions = workflowTransitionRepository
                .findByTenantIdAndWorkflowVersionIdOrderByPriorityAsc(claim.tenantId(), claim.versionId());
        WorkflowTransition selected = conditionEvaluator.selectTransition(step, transitions, context);
        UUID nextStepId = workflowStepRepository.findByTenantIdAndWorkflowVersionIdAndId(claim.tenantId(),
                        claim.versionId(), selected.getTargetStepId())
                .map(WorkflowStep::getId)
                .orElseThrow(() -> new WorkflowExecutionException("INVALID_TRANSITION_TARGET",
                        "The workflow transition target is unavailable."));
        return StepProcessingResult.success(context, resultSummary, nextStepId, false);
    }
}
