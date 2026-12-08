package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.workflow.dto.WorkflowExecutionEvidenceResponse;
import com.flowforge.backend.workflow.dto.WorkflowStepAttemptEvidenceResponse;
import com.flowforge.backend.workflow.dto.WorkflowStepExecutionEvidenceResponse;
import com.flowforge.backend.workflow.entity.StepAttempt;
import com.flowforge.backend.workflow.entity.StepExecution;
import com.flowforge.backend.workflow.entity.StepAttemptStatus;
import com.flowforge.backend.workflow.entity.WorkflowFailureClassification;
import com.flowforge.backend.workflow.entity.WorkflowFailureCategory;
import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;
import com.flowforge.backend.workflow.entity.WorkflowStep;
import com.flowforge.backend.workflow.entity.WorkflowVersion;
import com.flowforge.backend.workflow.repository.StepAttemptRepository;
import com.flowforge.backend.workflow.repository.StepExecutionRepository;
import com.flowforge.backend.workflow.repository.WorkflowInstanceRepository;
import com.flowforge.backend.workflow.repository.WorkflowStepRepository;
import com.flowforge.backend.workflow.repository.WorkflowVersionRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WorkflowExecutionEvidenceService {

    private static final int MAX_STEP_EXECUTIONS = 100;
    private static final int MAX_ATTEMPTS_PER_STEP = 10;
    private static final int MAX_TOTAL_ATTEMPTS = 1_000;

    private final WorkflowInstanceRepository instanceRepository;
    private final WorkflowVersionRepository versionRepository;
    private final WorkflowStepRepository workflowStepRepository;
    private final StepExecutionRepository stepExecutionRepository;
    private final StepAttemptRepository stepAttemptRepository;
    private final TenantAccessService tenantAccessService;
    private final RbacService rbacService;

    public WorkflowExecutionEvidenceService(WorkflowInstanceRepository instanceRepository,
                                            WorkflowVersionRepository versionRepository,
                                            WorkflowStepRepository workflowStepRepository,
                                            StepExecutionRepository stepExecutionRepository,
                                            StepAttemptRepository stepAttemptRepository,
                                            TenantAccessService tenantAccessService,
                                            RbacService rbacService) {
        this.instanceRepository = instanceRepository;
        this.versionRepository = versionRepository;
        this.workflowStepRepository = workflowStepRepository;
        this.stepExecutionRepository = stepExecutionRepository;
        this.stepAttemptRepository = stepAttemptRepository;
        this.tenantAccessService = tenantAccessService;
        this.rbacService = rbacService;
    }

    @Transactional(readOnly = true)
    public WorkflowExecutionEvidenceResponse getStepEvidence(UUID actorUserId, UUID tenantId, UUID instanceId) {
        requireReadPermission(actorUserId, tenantId);
        return load(tenantId, instanceId).response();
    }

    @Transactional(readOnly = true)
    public EvidenceSnapshot getFailedEvidence(UUID actorUserId, UUID tenantId, UUID instanceId) {
        requireReadPermission(actorUserId, tenantId);
        EvidenceSnapshot snapshot = load(tenantId, instanceId);
        if (snapshot.instance().getStatus() != WorkflowInstanceStatus.FAILED) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_INSTANCE_NOT_FAILED",
                    "Failure explanations are available only for failed workflow executions.");
        }
        return snapshot;
    }

    private EvidenceSnapshot load(UUID tenantId, UUID instanceId) {
        WorkflowInstance instance = instanceRepository.findByTenantIdAndId(tenantId, instanceId)
                .orElseThrow(WorkflowExecutionEvidenceService::notFound);
        WorkflowVersion version = versionRepository.findByTenantIdAndWorkflowDefinitionIdAndId(tenantId,
                        instance.getWorkflowDefinitionId(), instance.getWorkflowVersionId())
                .orElseThrow(WorkflowExecutionEvidenceService::notFound);
        List<WorkflowStep> definitions = workflowStepRepository
                .findByTenantIdAndWorkflowVersionIdOrderByStepKey(tenantId, version.getId());
        Map<UUID, WorkflowStep> definitionsById = new HashMap<>();
        definitions.forEach(step -> definitionsById.put(step.getId(), step));
        List<StepExecution> executions = stepExecutionRepository
                .findByTenantIdAndWorkflowInstanceIdOrderByCreatedAtAsc(tenantId, instanceId);
        Page<StepAttempt> attemptsPage = stepAttemptRepository.findByTenantIdAndWorkflowInstanceIdOrderByExecutionAndAttempt(
                tenantId, instanceId, PageRequest.of(0, MAX_TOTAL_ATTEMPTS));
        Map<UUID, List<StepAttempt>> attemptsByExecution = new HashMap<>();
        attemptsPage.getContent().forEach(attempt -> attemptsByExecution
                .computeIfAbsent(attempt.getStepExecutionId(), ignored -> new ArrayList<>()).add(attempt));

        boolean truncated = executions.size() > MAX_STEP_EXECUTIONS
                || attemptsPage.getTotalElements() > MAX_TOTAL_ATTEMPTS;
        List<WorkflowStepExecutionEvidenceResponse> stepEvidence = new ArrayList<>();
        for (StepExecution execution : executions.stream().limit(MAX_STEP_EXECUTIONS).toList()) {
            WorkflowStep definition = definitionsById.get(execution.getWorkflowStepId());
            if (definition == null || !definition.getWorkflowVersionId().equals(instance.getWorkflowVersionId())) {
                truncated = true;
                continue;
            }
            List<StepAttempt> attemptRecords = attemptsByExecution.getOrDefault(execution.getId(), List.of());
            if (attemptRecords.size() > MAX_ATTEMPTS_PER_STEP) {
                truncated = true;
                attemptRecords = attemptRecords.subList(attemptRecords.size() - MAX_ATTEMPTS_PER_STEP,
                        attemptRecords.size());
            }
            String errorCode = execution.getErrorCode() == null ? null
                    : WorkflowFailureClassification.safeErrorCode(execution.getErrorCode());
            Boolean retryable = errorCode == null ? null : retryableForExecution(errorCode, attemptRecords);
            stepEvidence.add(new WorkflowStepExecutionEvidenceResponse(execution.getId(),
                    WorkflowFailureClassification.safeText(definition.getStepKey(), 100),
                    WorkflowFailureClassification.safeText(definition.getName(), 160), definition.getType(),
                    execution.getStatus(), execution.getStartedAt(), execution.getFinishedAt(),
                    execution.getAttemptCount(), errorCode,
                    errorCode == null ? null : WorkflowFailureClassification.classify(errorCode,
                            Boolean.TRUE.equals(retryable)), retryable,
                    execution.getErrorMessage() == null ? null
                            : WorkflowFailureClassification.sanitizeMessage(execution.getErrorMessage()),
                    attemptRecords.stream().map(WorkflowExecutionEvidenceService::toAttemptEvidence).toList()));
        }
        WorkflowExecutionEvidenceResponse response = new WorkflowExecutionEvidenceResponse(instance.getId(),
                version.getId(), version.getVersionNumber(), instance.getStatus(), stepEvidence, truncated);
        return new EvidenceSnapshot(instance, version, response);
    }

    private void requireReadPermission(UUID actorUserId, UUID tenantId) {
        tenantAccessService.requireActiveTenantMembership(actorUserId, tenantId);
        rbacService.requirePermission(actorUserId, tenantId, "WORKFLOW_RUN_READ");
    }

    private static WorkflowStepAttemptEvidenceResponse toAttemptEvidence(StepAttempt attempt) {
        String code = attempt.getErrorCode() == null ? null
                : WorkflowFailureClassification.safeErrorCode(attempt.getErrorCode());
        Map<String, Object> details = attempt.getErrorDetails();
        Boolean retryable = code == null ? null : WorkflowFailureClassification.retryableFromDetails(details, code);
        WorkflowFailureCategory category = classification(attempt, code, details, retryable);
        Object rawMessage = details == null ? null : details.get("message");
        String message = rawMessage instanceof String value
                ? WorkflowFailureClassification.sanitizeMessage(value) : null;
        return new WorkflowStepAttemptEvidenceResponse(attempt.getId(), attempt.getAttemptNumber(), attempt.getStatus(),
                code, category, retryable, message, attempt.getStartedAt(), attempt.getFinishedAt());
    }

    private static WorkflowFailureCategory classification(StepAttempt attempt, String code,
                                                          Map<String, Object> details, Boolean retryable) {
        if (code == null || attempt.getStatus() == StepAttemptStatus.SUCCEEDED
                || attempt.getStatus() == StepAttemptStatus.CANCELLED) {
            return null;
        }
        return WorkflowFailureClassification.categoryFromDetails(details, code, Boolean.TRUE.equals(retryable));
    }

    private static Boolean retryableForExecution(String code, List<StepAttempt> attempts) {
        if ("RETRY_EXHAUSTED".equals(code) || "APPROVAL_REJECTED".equals(code)) return false;
        if (attempts.isEmpty()) return false;
        return WorkflowFailureClassification.retryableFromDetails(attempts.getLast().getErrorDetails(),
                attempts.getLast().getErrorCode());
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND",
                "The requested workflow execution was not found.");
    }

    public record EvidenceSnapshot(WorkflowInstance instance, WorkflowVersion version,
                                   WorkflowExecutionEvidenceResponse response) { }

}
