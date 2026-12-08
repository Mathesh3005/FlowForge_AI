package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.dto.WorkflowExecutionEvidenceResponse;
import com.flowforge.backend.workflow.dto.WorkflowStepAttemptEvidenceResponse;
import com.flowforge.backend.workflow.dto.WorkflowStepExecutionEvidenceResponse;
import com.flowforge.backend.workflow.entity.WorkflowFailureClassification;
import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.entity.WorkflowVersion;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class WorkflowFailureContextBuilder {

    public static final int MAX_CONTEXT_BYTES = 32_768;
    private static final int MAX_CONTEXT_STEPS = 40;
    private static final int MAX_CONTEXT_ATTEMPTS = 40;

    private final ObjectMapper objectMapper;

    public WorkflowFailureContextBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> build(WorkflowInstance instance, WorkflowVersion version,
                                     WorkflowExecutionEvidenceResponse evidence) {
        List<Map<String, Object>> steps = new ArrayList<>();
        List<Map<String, Object>> failureEvidence = new ArrayList<>();
        List<WorkflowStepExecutionEvidenceResponse> failedSteps = evidence.steps().stream()
                .filter(step -> step.failureCategory() != null).toList();
        List<WorkflowStepExecutionEvidenceResponse> selectedSteps = new ArrayList<>();
        failedSteps.forEach(step -> addIfAbsent(selectedSteps, step));
        evidence.steps().stream().filter(step -> !selectedSteps.contains(step))
                .limit(Math.max(0, MAX_CONTEXT_STEPS - selectedSteps.size())).forEach(selectedSteps::add);
        int remainingAttempts = MAX_CONTEXT_ATTEMPTS;
        for (WorkflowStepExecutionEvidenceResponse step : selectedSteps) {
            Map<String, Object> safeStep = new LinkedHashMap<>();
            safeStep.put("evidenceId", step.evidenceId().toString());
            safeStep.put("stepKey", WorkflowFailureClassification.safeText(step.stepKey(), 100));
            safeStep.put("stepName", WorkflowFailureClassification.safeText(step.stepName(), 160));
            safeStep.put("stepType", step.stepType().name());
            safeStep.put("executionStatus", step.executionStatus().name());
            if (step.errorCode() != null) safeStep.put("errorCode", step.errorCode());
            if (step.failureCategory() != null) safeStep.put("failureCategory", step.failureCategory().name());
            if (step.retryable() != null) safeStep.put("retryable", step.retryable());
            if (step.errorMessage() != null) {
                safeStep.put("errorMessage", WorkflowFailureClassification.safeText(step.errorMessage(), 300));
            }
            steps.add(safeStep);
            if (step.failureCategory() != null) failureEvidence.add(safeStep);
            for (WorkflowStepAttemptEvidenceResponse attempt : step.attempts().stream()
                    .filter(item -> item.failureCategory() != null)
                    .limit(remainingAttempts).toList()) {
                Map<String, Object> safeAttempt = new LinkedHashMap<>();
                safeAttempt.put("evidenceId", attempt.evidenceId().toString());
                safeAttempt.put("stepKey", safeStep.get("stepKey"));
                safeAttempt.put("attemptNumber", attempt.attemptNumber());
                safeAttempt.put("status", attempt.status().name());
                if (attempt.errorCode() != null) safeAttempt.put("errorCode", attempt.errorCode());
                safeAttempt.put("failureCategory", attempt.failureCategory().name());
                if (attempt.retryable() != null) safeAttempt.put("retryable", attempt.retryable());
                if (attempt.errorMessage() != null) {
                    safeAttempt.put("errorMessage", WorkflowFailureClassification.safeText(attempt.errorMessage(), 300));
                }
                failureEvidence.add(safeAttempt);
                remainingAttempts--;
            }
            if (remainingAttempts == 0) break;
        }

        Map<String, Object> context = new LinkedHashMap<>();
        context.put("workflow", Map.of("versionNumber", version.getVersionNumber(), "steps", steps));
        context.put("execution", Map.of("status", instance.getStatus().name(),
                "workflowVersionId", version.getId().toString()));
        context.put("failureEvidence", failureEvidence);
        ensureContextWithinLimit(context);
        return context;
    }

    private void ensureContextWithinLimit(Map<String, Object> context) {
        try {
            if (objectMapper.writeValueAsBytes(context).length > MAX_CONTEXT_BYTES) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_CONTEXT_TOO_LARGE",
                        "The persisted failure evidence exceeds the explanation service limit.");
            }
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_CONTEXT_INVALID",
                    "The failure evidence could not be prepared for explanation.");
        }
    }

    private static void addIfAbsent(List<WorkflowStepExecutionEvidenceResponse> steps,
                                    WorkflowStepExecutionEvidenceResponse candidate) {
        if (steps.size() < MAX_CONTEXT_STEPS && !steps.contains(candidate)) steps.add(candidate);
    }
}
