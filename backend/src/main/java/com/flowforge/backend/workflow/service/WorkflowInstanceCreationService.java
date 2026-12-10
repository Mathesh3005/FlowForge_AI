package com.flowforge.backend.workflow.service;

import com.flowforge.backend.audit.service.AuditEventService;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.config.WorkflowInputLimitsProperties;
import com.flowforge.backend.workflow.dto.StartWorkflowRequest;
import com.flowforge.backend.workflow.entity.StepExecution;
import com.flowforge.backend.workflow.entity.WorkflowDefinition;
import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.entity.WorkflowStatus;
import com.flowforge.backend.workflow.entity.WorkflowStep;
import com.flowforge.backend.workflow.entity.WorkflowVersion;
import com.flowforge.backend.workflow.entity.WorkflowVersionStatus;
import com.flowforge.backend.workflow.repository.StepExecutionRepository;
import com.flowforge.backend.workflow.repository.WorkflowDefinitionRepository;
import com.flowforge.backend.workflow.repository.WorkflowInstanceRepository;
import com.flowforge.backend.workflow.repository.WorkflowStepRepository;
import com.flowforge.backend.workflow.repository.WorkflowVersionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WorkflowInstanceCreationService {

    private final WorkflowDefinitionRepository definitionRepository;
    private final WorkflowVersionRepository versionRepository;
    private final WorkflowStepRepository stepRepository;
    private final WorkflowInstanceRepository instanceRepository;
    private final StepExecutionRepository stepExecutionRepository;
    private final WorkflowInputLimitsProperties inputLimits;
    private final AuditEventService auditEventService;

    public WorkflowInstanceCreationService(WorkflowDefinitionRepository definitionRepository,
                                           WorkflowVersionRepository versionRepository,
                                           WorkflowStepRepository stepRepository,
                                           WorkflowInstanceRepository instanceRepository,
                                           StepExecutionRepository stepExecutionRepository,
                                           WorkflowInputLimitsProperties inputLimits,
                                           AuditEventService auditEventService) {
        this.definitionRepository = definitionRepository;
        this.versionRepository = versionRepository;
        this.stepRepository = stepRepository;
        this.instanceRepository = instanceRepository;
        this.stepExecutionRepository = stepExecutionRepository;
        this.inputLimits = inputLimits;
        this.auditEventService = auditEventService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public CreationResult create(UUID tenantId, UUID workflowId, UUID requesterUserId, UUID requesterMembershipId,
                                 String idempotencyKey, StartWorkflowRequest request, boolean canReadPayload) {
        WorkflowInstance existing = instanceRepository.findByTenantIdAndRequestedByMembershipIdAndIdempotencyKey(
                tenantId, requesterMembershipId, idempotencyKey).orElse(null);
        if (existing != null) {
            requireSameRequest(existing, workflowId, request.inputData());
            recordPayloadAccess(tenantId, requesterUserId, requesterMembershipId, existing, canReadPayload);
            return new CreationResult(existing, false);
        }

        WorkflowDefinition definition = definitionRepository.findForUpdate(tenantId, workflowId)
                .orElseThrow(WorkflowInstanceCreationService::workflowNotFound);
        existing = instanceRepository.findByTenantIdAndRequestedByMembershipIdAndIdempotencyKey(
                tenantId, requesterMembershipId, idempotencyKey).orElse(null);
        if (existing != null) {
            requireSameRequest(existing, workflowId, request.inputData());
            recordPayloadAccess(tenantId, requesterUserId, requesterMembershipId, existing, canReadPayload);
            return new CreationResult(existing, false);
        }
        if (definition.getStatus() != WorkflowStatus.PUBLISHED || definition.getCurrentPublishedVersionId() == null) {
            throw conflict("WORKFLOW_NOT_EXECUTABLE", "Only active workflows with a published version can be started.");
        }

        WorkflowVersion version = versionRepository.findByTenantIdAndWorkflowDefinitionIdAndId(tenantId, workflowId,
                        definition.getCurrentPublishedVersionId())
                .filter(published -> published.getStatus() == WorkflowVersionStatus.PUBLISHED)
                .orElseThrow(() -> conflict("PUBLISHED_VERSION_REQUIRED",
                        "The workflow does not have an executable published version."));
        WorkflowInputValidator.validateInput(version.getInputSchema(), request.inputData(), inputLimits);

        List<WorkflowStep> startSteps = stepRepository.findStartSteps(tenantId, version.getId());
        if (startSteps.size() != 1) {
            throw conflict("WORKFLOW_NOT_EXECUTABLE", "The published workflow has an invalid start step.");
        }

        Instant now = Instant.now();
        WorkflowInstance instance = new WorkflowInstance(tenantId, workflowId, version.getId(), requesterMembershipId,
                request.inputData(), idempotencyKey);
        instance.start(now);
        instanceRepository.saveAndFlush(instance);
        stepExecutionRepository.saveAndFlush(new StepExecution(tenantId, instance.getId(), version.getId(),
                startSteps.getFirst().getId(), request.inputData()));
        auditEventService.recordUserEvent(tenantId, requesterUserId, requesterMembershipId,
                "WORKFLOW_EXECUTION_STARTED", "WORKFLOW_EXECUTION", instance.getId(),
                Map.of("status", instance.getStatus().name()));
        recordPayloadAccess(tenantId, requesterUserId, requesterMembershipId, instance, canReadPayload);
        return new CreationResult(instance, true);
    }

    private void recordPayloadAccess(UUID tenantId, UUID actorUserId, UUID actorMembershipId,
                                     WorkflowInstance instance, boolean canReadPayload) {
        if (canReadPayload) {
            auditEventService.recordUserEvent(tenantId, actorUserId, actorMembershipId,
                    "WORKFLOW_EXECUTION_PAYLOAD_ACCESSED", "WORKFLOW_EXECUTION", instance.getId(),
                    Map.of("accessType", "PAYLOAD_READ"));
        }
    }

    private static void requireSameRequest(WorkflowInstance existing, UUID workflowId, Map<String, Object> inputData) {
        if (!existing.getWorkflowDefinitionId().equals(workflowId) || !existing.getInputData().equals(inputData)) {
            throw conflict("IDEMPOTENCY_KEY_REUSED", "The idempotency key was already used for a different request.");
        }
    }

    private static ApiException workflowNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested workflow was not found.");
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    public record CreationResult(WorkflowInstance instance, boolean created) { }
}
