package com.flowforge.backend.workflow.service;

import com.flowforge.backend.audit.service.AuditEventService;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.workflow.dto.WorkflowDefinitionUpdateRequest;
import com.flowforge.backend.workflow.dto.WorkflowStepDefinitionRequest;
import com.flowforge.backend.workflow.dto.WorkflowStepResponse;
import com.flowforge.backend.workflow.dto.WorkflowTransitionDefinitionRequest;
import com.flowforge.backend.workflow.dto.WorkflowTransitionResponse;
import com.flowforge.backend.workflow.dto.WorkflowValidationResponse;
import com.flowforge.backend.workflow.dto.WorkflowVersionCreateRequest;
import com.flowforge.backend.workflow.dto.WorkflowVersionResponse;
import com.flowforge.backend.workflow.dto.WorkflowVersionSummaryResponse;
import com.flowforge.backend.workflow.entity.WorkflowDefinition;
import com.flowforge.backend.workflow.entity.WorkflowStatus;
import com.flowforge.backend.workflow.entity.WorkflowStep;
import com.flowforge.backend.workflow.entity.WorkflowTransition;
import com.flowforge.backend.workflow.entity.WorkflowVersion;
import com.flowforge.backend.workflow.entity.WorkflowVersionStatus;
import com.flowforge.backend.workflow.repository.WorkflowDefinitionRepository;
import com.flowforge.backend.workflow.repository.WorkflowStepRepository;
import com.flowforge.backend.workflow.repository.WorkflowTransitionRepository;
import com.flowforge.backend.workflow.repository.WorkflowVersionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class WorkflowVersionService {

    private final WorkflowDefinitionRepository workflowRepository;
    private final WorkflowVersionRepository versionRepository;
    private final WorkflowStepRepository stepRepository;
    private final WorkflowTransitionRepository transitionRepository;
    private final TenantAccessService tenantAccessService;
    private final RbacService rbacService;
    private final WorkflowGraphValidator graphValidator;
    private final AuditEventService auditEventService;

    public WorkflowVersionService(WorkflowDefinitionRepository workflowRepository,
                                  WorkflowVersionRepository versionRepository,
                                  WorkflowStepRepository stepRepository,
                                  WorkflowTransitionRepository transitionRepository,
                                  TenantAccessService tenantAccessService, RbacService rbacService,
                                  WorkflowGraphValidator graphValidator, AuditEventService auditEventService) {
        this.workflowRepository = workflowRepository;
        this.versionRepository = versionRepository;
        this.stepRepository = stepRepository;
        this.transitionRepository = transitionRepository;
        this.tenantAccessService = tenantAccessService;
        this.rbacService = rbacService;
        this.graphValidator = graphValidator;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public WorkflowVersionResponse create(UUID actorUserId, UUID tenantId, UUID workflowId,
                                          WorkflowVersionCreateRequest request) {
        TenantMembership actor = requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        WorkflowDefinition definition = lockDefinition(tenantId, workflowId);
        requireNotArchived(definition);
        int nextVersion = versionRepository
                .findFirstByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(tenantId, workflowId)
                .map(version -> version.getVersionNumber() + 1).orElse(1);

        WorkflowVersion source = request.sourceVersionId() == null ? null : versionRepository
                .findByTenantIdAndWorkflowDefinitionIdAndId(tenantId, workflowId, request.sourceVersionId())
                .orElseThrow(WorkflowVersionService::notFound);
        WorkflowVersion version = versionRepository.saveAndFlush(new WorkflowVersion(tenantId, workflowId,
                nextVersion, actor.getId(), source == null ? "MANUAL" : source.getTriggerType(),
                source == null ? Map.of("type", "object") : new HashMap<>(source.getInputSchema()),
                source == null ? Map.of() : new HashMap<>(source.getDefinitionMetadata())));
        if (source != null) {
            copyGraph(tenantId, source.getId(), version.getId());
        }
        auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "WORKFLOW_VERSION_CREATED",
                "WORKFLOW_VERSION", version.getId(), Map.of("versionNumber", version.getVersionNumber()));
        return toResponse(version, tenantId);
    }

    @Transactional(readOnly = true)
    public void checkGenerationEligibility(UUID actorUserId, UUID tenantId, UUID workflowId) {
        requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        WorkflowDefinition definition = workflowRepository.findByTenantIdAndId(tenantId, workflowId)
                .orElseThrow(WorkflowVersionService::notFound);
        requireNotArchived(definition);
    }

    @Transactional
    public WorkflowVersionResponse createGeneratedDraft(UUID actorUserId, UUID tenantId, UUID workflowId,
                                                         WorkflowDefinitionUpdateRequest request) {
        TenantMembership actor = requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        WorkflowDefinition definition = lockDefinition(tenantId, workflowId);
        requireNotArchived(definition);

        String triggerType = normalizeTriggerType(request.triggerType());
        validateInputSchema(request.inputSchema());
        if (request.definitionMetadata() == null || !request.definitionMetadata().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_DEFINITION_METADATA",
                    "Generated workflow metadata must be empty.");
        }
        validateStepKeys(request.steps());
        validateTransitionReferences(request.steps(), request.transitions());
        WorkflowValidationResponse validation = graphValidator.validate(request.steps(), request.transitions());
        if (!validation.valid()) {
            List<com.flowforge.backend.common.exception.ApiErrorResponse.FieldError> fieldErrors =
                    validation.issues().stream().map(issue ->
                            new com.flowforge.backend.common.exception.ApiErrorResponse.FieldError(
                                    issue.path().startsWith("steps.") ? "steps" : issue.path(),
                                    issue.code(), "Generated workflow is invalid.")).toList();
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_GENERATION_INVALID_OUTPUT",
                    "The generated workflow did not pass validation.", fieldErrors);
        }

        int nextVersion = versionRepository
                .findFirstByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(tenantId, workflowId)
                .map(version -> version.getVersionNumber() + 1).orElse(1);
        WorkflowVersion version = versionRepository.saveAndFlush(new WorkflowVersion(tenantId, workflowId,
                nextVersion, actor.getId(), triggerType, request.inputSchema(), request.definitionMetadata()));
        try {
            List<WorkflowStep> steps = request.steps().stream().map(step -> new WorkflowStep(tenantId, version.getId(),
                    step.stepKey(), step.name().trim(), step.type(), step.configuration(), step.positionX(),
                    step.positionY())).toList();
            stepRepository.saveAllAndFlush(steps);
            Map<String, UUID> stepIds = new HashMap<>();
            steps.forEach(step -> stepIds.put(step.getStepKey(), step.getId()));
            List<WorkflowTransition> transitions = request.transitions().stream().map(transition ->
                    new WorkflowTransition(tenantId, version.getId(), stepIds.get(transition.sourceStepKey()),
                            stepIds.get(transition.targetStepKey()), transition.condition(), transition.priority()))
                    .toList();
            transitionRepository.saveAllAndFlush(transitions);
            WorkflowVersion savedVersion = versionRepository.saveAndFlush(version);
            auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "WORKFLOW_VERSION_CREATED",
                    "WORKFLOW_VERSION", savedVersion.getId(),
                    Map.of("versionNumber", savedVersion.getVersionNumber()));
            return toResponse(savedVersion, tenantId);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_DEFINITION_CONFLICT",
                    "The generated workflow definition contains conflicting graph records.", exception);
        }
    }

    @Transactional(readOnly = true)
    public List<WorkflowVersionSummaryResponse> history(UUID actorUserId, UUID tenantId, UUID workflowId) {
        return history(actorUserId, tenantId, workflowId, 0, 100).content();
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkflowVersionSummaryResponse> history(UUID actorUserId, UUID tenantId, UUID workflowId,
                                                                 int page, int size) {
        requirePermission(actorUserId, tenantId, "WORKFLOW_READ");
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE",
                    "Page must be non-negative and size must be between 1 and 100.");
        }
        workflowRepository.findByTenantIdAndId(tenantId, workflowId).orElseThrow(WorkflowVersionService::notFound);
        Page<WorkflowVersion> versions = versionRepository
                .findByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(tenantId, workflowId,
                        PageRequest.of(page, size));
        return PageResponse.from(versions.map(WorkflowVersionService::toSummary));
    }

    @Transactional(readOnly = true)
    public WorkflowVersionResponse get(UUID actorUserId, UUID tenantId, UUID workflowId, UUID versionId) {
        requirePermission(actorUserId, tenantId, "WORKFLOW_READ");
        WorkflowVersion version = findVersion(tenantId, workflowId, versionId);
        return toResponse(version, tenantId);
    }

    @Transactional
    public WorkflowVersionResponse updateDefinition(UUID actorUserId, UUID tenantId, UUID workflowId, UUID versionId,
                                                    WorkflowDefinitionUpdateRequest request) {
        TenantMembership actor = requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        WorkflowDefinition definition = lockDefinition(tenantId, workflowId);
        requireNotArchived(definition);
        WorkflowVersion version = lockVersion(tenantId, workflowId, versionId);
        requireDraft(version);
        String triggerType = normalizeTriggerType(request.triggerType());
        validateInputSchema(request.inputSchema());
        validateStepKeys(request.steps());
        validateTransitionReferences(request.steps(), request.transitions());

        version.updateDefinition(triggerType, request.inputSchema(), request.definitionMetadata());
        try {
            transitionRepository.deleteByTenantIdAndWorkflowVersionId(tenantId, versionId);
            transitionRepository.flush();
            stepRepository.deleteByTenantIdAndWorkflowVersionId(tenantId, versionId);
            stepRepository.flush();

            List<WorkflowStep> steps = request.steps().stream().map(step -> new WorkflowStep(tenantId, versionId,
                    step.stepKey(), step.name().trim(), step.type(), step.configuration(), step.positionX(),
                    step.positionY())).toList();
            stepRepository.saveAllAndFlush(steps);
            Map<String, UUID> stepIds = new HashMap<>();
            steps.forEach(step -> stepIds.put(step.getStepKey(), step.getId()));
            List<WorkflowTransition> transitions = request.transitions().stream().map(transition ->
                    new WorkflowTransition(tenantId, versionId, stepIds.get(transition.sourceStepKey()),
                            stepIds.get(transition.targetStepKey()), transition.condition(), transition.priority()))
                    .toList();
            transitionRepository.saveAllAndFlush(transitions);
            WorkflowVersion savedVersion = versionRepository.saveAndFlush(version);
            auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "WORKFLOW_VERSION_UPDATED",
                    "WORKFLOW_VERSION", savedVersion.getId(),
                    Map.of("versionNumber", savedVersion.getVersionNumber()));
            return toResponse(savedVersion, tenantId);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_DEFINITION_CONFLICT",
                    "The workflow definition contains duplicate or conflicting graph records.", exception);
        }
    }

    @Transactional(readOnly = true)
    public WorkflowValidationResponse validate(UUID actorUserId, UUID tenantId, UUID workflowId, UUID versionId) {
        requirePermission(actorUserId, tenantId, "WORKFLOW_READ");
        WorkflowVersion version = findVersion(tenantId, workflowId, versionId);
        return validateGraph(version, tenantId);
    }

    @Transactional
    public WorkflowVersionResponse publish(UUID actorUserId, UUID tenantId, UUID workflowId, UUID versionId) {
        TenantMembership actor = requirePermission(actorUserId, tenantId, "WORKFLOW_PUBLISH");
        WorkflowDefinition definition = lockDefinition(tenantId, workflowId);
        requireNotArchived(definition);
        WorkflowVersion version = lockVersion(tenantId, workflowId, versionId);
        requireDraft(version);
        validateInputSchema(version.getInputSchema());
        WorkflowValidationResponse result = validateGraph(version, tenantId);
        if (!result.valid()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WORKFLOW_VALIDATION_FAILED",
                    "The workflow graph must pass validation before publication.");
        }
        version.publish(actor.getId());
        definition.publish(version.getId());
        try {
            workflowRepository.saveAndFlush(definition);
            WorkflowVersion publishedVersion = versionRepository.saveAndFlush(version);
            auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "WORKFLOW_PUBLISHED",
                    "WORKFLOW_VERSION", publishedVersion.getId(),
                    Map.of("versionNumber", publishedVersion.getVersionNumber(), "status",
                            WorkflowVersionStatus.PUBLISHED.name()));
            return toResponse(publishedVersion, tenantId);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_PUBLICATION_CONFLICT",
                    "The workflow version could not be published concurrently.", exception);
        }
    }

    @Transactional
    public WorkflowVersionResponse retire(UUID actorUserId, UUID tenantId, UUID workflowId, UUID versionId) {
        TenantMembership actor = requirePermission(actorUserId, tenantId, "WORKFLOW_PUBLISH");
        WorkflowDefinition definition = lockDefinition(tenantId, workflowId);
        WorkflowVersion version = lockVersion(tenantId, workflowId, versionId);
        if (version.getStatus() == WorkflowVersionStatus.RETIRED) {
            return toResponse(version, tenantId);
        }
        version.retire();
        if (version.getId().equals(definition.getCurrentPublishedVersionId())) {
            definition.clearCurrentPublishedVersion();
            workflowRepository.saveAndFlush(definition);
        }
        WorkflowVersion retiredVersion = versionRepository.saveAndFlush(version);
        auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "WORKFLOW_VERSION_RETIRED",
                "WORKFLOW_VERSION", retiredVersion.getId(),
                Map.of("versionNumber", retiredVersion.getVersionNumber(), "status",
                        WorkflowVersionStatus.RETIRED.name()));
        return toResponse(retiredVersion, tenantId);
    }

    WorkflowVersion lockVersion(UUID tenantId, UUID workflowId, UUID versionId) {
        return versionRepository.findForUpdate(tenantId, workflowId, versionId)
                .orElseThrow(WorkflowVersionService::notFound);
    }

    private WorkflowDefinition lockDefinition(UUID tenantId, UUID workflowId) {
        return workflowRepository.findForUpdate(tenantId, workflowId)
                .orElseThrow(WorkflowVersionService::notFound);
    }

    WorkflowVersion findVersion(UUID tenantId, UUID workflowId, UUID versionId) {
        workflowRepository.findByTenantIdAndId(tenantId, workflowId).orElseThrow(WorkflowVersionService::notFound);
        return versionRepository.findByTenantIdAndWorkflowDefinitionIdAndId(tenantId, workflowId, versionId)
                .orElseThrow(WorkflowVersionService::notFound);
    }

    private TenantMembership requirePermission(UUID actorUserId, UUID tenantId, String permission) {
        TenantMembership membership = tenantAccessService.requireActiveTenantMembership(actorUserId, tenantId);
        rbacService.requirePermission(actorUserId, tenantId, permission);
        return membership;
    }

    private void copyGraph(UUID tenantId, UUID sourceVersionId, UUID targetVersionId) {
        List<WorkflowStep> sourceSteps = stepRepository
                .findByTenantIdAndWorkflowVersionIdOrderByStepKey(tenantId, sourceVersionId);
        List<WorkflowStep> copies = sourceSteps.stream().map(step -> new WorkflowStep(tenantId, targetVersionId,
                step.getStepKey(), step.getName(), step.getType(), new HashMap<>(step.getConfiguration()),
                step.getPositionX(), step.getPositionY())).toList();
        stepRepository.saveAllAndFlush(copies);
        Map<UUID, UUID> stepIds = new HashMap<>();
        for (int i = 0; i < sourceSteps.size(); i++) {
            stepIds.put(sourceSteps.get(i).getId(), copies.get(i).getId());
        }
        List<WorkflowTransition> sourceTransitions = transitionRepository
                .findByTenantIdAndWorkflowVersionIdOrderByPriorityAsc(tenantId, sourceVersionId);
        List<WorkflowTransition> transitionCopies = sourceTransitions.stream().map(transition ->
                new WorkflowTransition(tenantId, targetVersionId, stepIds.get(transition.getSourceStepId()),
                        stepIds.get(transition.getTargetStepId()), transition.getConditionExpression() == null ? null
                        : new HashMap<>(transition.getConditionExpression()), transition.getPriority())).toList();
        transitionRepository.saveAllAndFlush(transitionCopies);
    }

    private WorkflowValidationResponse validateGraph(WorkflowVersion version, UUID tenantId) {
        List<WorkflowStep> steps = stepRepository
                .findByTenantIdAndWorkflowVersionIdOrderByStepKey(tenantId, version.getId());
        List<WorkflowTransition> transitions = transitionRepository
                .findByTenantIdAndWorkflowVersionIdOrderByPriorityAsc(tenantId, version.getId());
        Map<UUID, WorkflowStep> stepsById = new HashMap<>();
        steps.forEach(step -> stepsById.put(step.getId(), step));
        List<WorkflowStepDefinitionRequest> stepRequests = steps.stream().map(step -> new WorkflowStepDefinitionRequest(
                step.getStepKey(), step.getName(), step.getType(), step.getConfiguration(),
                step.getPositionX(), step.getPositionY())).toList();
        List<WorkflowTransitionDefinitionRequest> transitionRequests = transitions.stream().map(transition -> {
            WorkflowStep source = stepsById.get(transition.getSourceStepId());
            WorkflowStep target = stepsById.get(transition.getTargetStepId());
            return new WorkflowTransitionDefinitionRequest(source == null ? null : source.getStepKey(),
                    target == null ? null : target.getStepKey(), transition.getConditionExpression(),
                    transition.getPriority());
        }).toList();
        return graphValidator.validate(stepRequests, transitionRequests);
    }

    private WorkflowVersionResponse toResponse(WorkflowVersion version, UUID tenantId) {
        List<WorkflowStep> steps = stepRepository
                .findByTenantIdAndWorkflowVersionIdOrderByStepKey(tenantId, version.getId());
        Map<UUID, WorkflowStep> stepsById = new HashMap<>();
        steps.forEach(step -> stepsById.put(step.getId(), step));
        List<WorkflowStepResponse> stepResponses = steps.stream().map(step -> new WorkflowStepResponse(step.getId(),
                step.getStepKey(), step.getName(), step.getType(), step.getConfiguration(), step.getPositionX(),
                step.getPositionY(), step.getCreatedAt())).toList();
        List<WorkflowTransitionResponse> transitionResponses = transitionRepository
                .findByTenantIdAndWorkflowVersionIdOrderByPriorityAsc(tenantId, version.getId())
                .stream().map(transition -> {
                    WorkflowStep source = stepsById.get(transition.getSourceStepId());
                    WorkflowStep target = stepsById.get(transition.getTargetStepId());
                    return new WorkflowTransitionResponse(transition.getId(), transition.getSourceStepId(),
                            source == null ? null : source.getStepKey(), transition.getTargetStepId(),
                            target == null ? null : target.getStepKey(), transition.getConditionExpression(),
                            transition.getPriority(), transition.getCreatedAt());
                }).toList();
        return new WorkflowVersionResponse(version.getId(), version.getWorkflowDefinitionId(),
                version.getVersionNumber(), version.getStatus(), version.getTriggerType(), version.getInputSchema(),
                version.getDefinitionMetadata(), version.getCreatedByMembershipId(),
                version.getPublishedByMembershipId(), version.getPublishedAt(), version.getCreatedAt(),
                stepResponses, transitionResponses);
    }

    private static WorkflowVersionSummaryResponse toSummary(WorkflowVersion version) {
        return new WorkflowVersionSummaryResponse(version.getId(), version.getVersionNumber(), version.getStatus(),
                version.getTriggerType(), version.getPublishedAt(), version.getCreatedAt());
    }

    private static void validateStepKeys(List<WorkflowStepDefinitionRequest> steps) {
        Set<String> keys = new HashSet<>();
        for (WorkflowStepDefinitionRequest step : steps) {
            if (!keys.add(step.stepKey())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "DUPLICATE_STEP_KEY",
                        "Step keys must be unique within a version.");
            }
        }
    }

    private static void validateTransitionReferences(List<WorkflowStepDefinitionRequest> steps,
                                                     List<WorkflowTransitionDefinitionRequest> transitions) {
        Set<String> keys = steps.stream().map(WorkflowStepDefinitionRequest::stepKey)
                .collect(java.util.stream.Collectors.toSet());
        for (WorkflowTransitionDefinitionRequest transition : transitions) {
            if (!keys.contains(transition.sourceStepKey()) || !keys.contains(transition.targetStepKey())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TRANSITION_ENDPOINT",
                        "Transition endpoints must reference steps in this workflow version.");
            }
            if (transition.sourceStepKey().equals(transition.targetStepKey())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TRANSITION_ENDPOINT",
                        "A transition cannot target its source step.");
            }
        }
    }

    private static void validateInputSchema(Map<String, Object> inputSchema) {
        WorkflowInputValidator.validateSchema(inputSchema);
    }

    private static String normalizeTriggerType(String triggerType) {
        String normalized = triggerType == null ? "" : triggerType.trim().toUpperCase(Locale.ROOT);
        if (!"MANUAL".equals(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_TRIGGER_TYPE",
                    "Only MANUAL workflow triggers are supported in this milestone.");
        }
        return normalized;
    }

    private static void requireNotArchived(WorkflowDefinition definition) {
        if (definition.getStatus() == WorkflowStatus.ARCHIVED) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_ARCHIVED",
                    "The workflow must be activated before its versions can be changed.");
        }
    }

    private static void requireDraft(WorkflowVersion version) {
        if (version.getStatus() != WorkflowVersionStatus.DRAFT) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_NOT_EDITABLE",
                    "Only draft workflow versions can be changed or published.");
        }
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND",
                "The requested workflow version was not found.");
    }
}
