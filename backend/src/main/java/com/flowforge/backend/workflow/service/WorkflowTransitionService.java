package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.workflow.dto.WorkflowTransitionRequest;
import com.flowforge.backend.workflow.dto.WorkflowTransitionResponse;
import com.flowforge.backend.workflow.entity.WorkflowDefinition;
import com.flowforge.backend.workflow.entity.WorkflowStep;
import com.flowforge.backend.workflow.entity.WorkflowTransition;
import com.flowforge.backend.workflow.entity.WorkflowVersion;
import com.flowforge.backend.workflow.entity.WorkflowStatus;
import com.flowforge.backend.workflow.entity.WorkflowVersionStatus;
import com.flowforge.backend.workflow.repository.WorkflowStepRepository;
import com.flowforge.backend.workflow.repository.WorkflowTransitionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class WorkflowTransitionService {

    private final WorkflowDefinitionService definitionService;
    private final WorkflowVersionService versionService;
    private final WorkflowStepRepository stepRepository;
    private final WorkflowTransitionRepository transitionRepository;
    private final RbacService rbacService;
    private final WorkflowGraphValidator graphValidator;

    public WorkflowTransitionService(WorkflowDefinitionService definitionService,
                                    WorkflowVersionService versionService,
                                    WorkflowStepRepository stepRepository,
                                    WorkflowTransitionRepository transitionRepository,
                                    RbacService rbacService, WorkflowGraphValidator graphValidator) {
        this.definitionService = definitionService;
        this.versionService = versionService;
        this.stepRepository = stepRepository;
        this.transitionRepository = transitionRepository;
        this.rbacService = rbacService;
        this.graphValidator = graphValidator;
    }

    @Transactional
    public WorkflowTransitionResponse create(UUID actorUserId, UUID tenantId, UUID workflowId, UUID versionId,
                                             WorkflowTransitionRequest request) {
        rbacService.requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        WorkflowDefinition definition = definitionService.lockDefinition(tenantId, workflowId);
        requireNotArchived(definition);
        WorkflowVersion version = versionService.lockVersion(tenantId, workflowId, versionId);
        requireDraft(version);
        WorkflowStep source = requireStep(tenantId, versionId, request.sourceStepId());
        WorkflowStep target = requireStep(tenantId, versionId, request.targetStepId());
        validateEndpoints(source, target);
        validateCondition(request.condition());
        List<WorkflowTransition> existing = transitions(tenantId, versionId);
        validateUniqueRouteAndPriority(existing, null, source.getId(), target.getId(), request.condition(),
                request.priority());
        try {
            WorkflowTransition transition = transitionRepository.saveAndFlush(new WorkflowTransition(tenantId,
                    versionId, source.getId(), target.getId(), request.condition(), request.priority()));
            return toResponse(transition, tenantId, versionId);
        } catch (DataIntegrityViolationException exception) {
            throw conflict("TRANSITION_CONFLICT", "A matching transition already exists in this version.", exception);
        }
    }

    @Transactional
    public WorkflowTransitionResponse update(UUID actorUserId, UUID tenantId, UUID workflowId, UUID versionId,
                                             UUID transitionId, WorkflowTransitionRequest request) {
        rbacService.requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        requireNotArchived(definitionService.lockDefinition(tenantId, workflowId));
        WorkflowVersion version = versionService.lockVersion(tenantId, workflowId, versionId);
        requireDraft(version);
        WorkflowTransition transition = transitionRepository
                .findByTenantIdAndWorkflowVersionIdAndId(tenantId, versionId, transitionId)
                .orElseThrow(WorkflowTransitionService::notFound);
        WorkflowStep source = requireStep(tenantId, versionId, request.sourceStepId());
        WorkflowStep target = requireStep(tenantId, versionId, request.targetStepId());
        validateEndpoints(source, target);
        validateCondition(request.condition());
        validateUniqueRouteAndPriority(transitions(tenantId, versionId), transitionId, source.getId(), target.getId(),
                request.condition(), request.priority());
        transition.update(source.getId(), target.getId(), request.condition(), request.priority());
        try {
            return toResponse(transitionRepository.saveAndFlush(transition), tenantId, versionId);
        } catch (DataIntegrityViolationException exception) {
            throw conflict("TRANSITION_CONFLICT", "A matching transition already exists in this version.", exception);
        }
    }

    @Transactional
    public void delete(UUID actorUserId, UUID tenantId, UUID workflowId, UUID versionId, UUID transitionId) {
        rbacService.requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        requireNotArchived(definitionService.lockDefinition(tenantId, workflowId));
        WorkflowVersion version = versionService.lockVersion(tenantId, workflowId, versionId);
        requireDraft(version);
        WorkflowTransition transition = transitionRepository
                .findByTenantIdAndWorkflowVersionIdAndId(tenantId, versionId, transitionId)
                .orElseThrow(WorkflowTransitionService::notFound);
        transitionRepository.delete(transition);
    }

    private WorkflowStep requireStep(UUID tenantId, UUID versionId, UUID stepId) {
        return stepRepository.findByTenantIdAndWorkflowVersionIdAndId(tenantId, versionId, stepId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TRANSITION_ENDPOINT",
                        "Transition endpoints must belong to this workflow version."));
    }

    private List<WorkflowTransition> transitions(UUID tenantId, UUID versionId) {
        return transitionRepository.findByTenantIdAndWorkflowVersionIdOrderByPriorityAsc(tenantId, versionId);
    }

    private void validateCondition(Map<String, Object> condition) {
        if (!graphValidator.validateCondition(condition, "condition").isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TRANSITION_CONDITION",
                    "The transition condition does not match the supported declarative condition format.");
        }
    }

    private static void validateEndpoints(WorkflowStep source, WorkflowStep target) {
        if (source.getId().equals(target.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TRANSITION_ENDPOINT",
                    "A transition cannot target its source step.");
        }
    }

    private static void validateUniqueRouteAndPriority(List<WorkflowTransition> existing, UUID excludedId,
                                                       UUID sourceId, UUID targetId,
                                                       Map<String, Object> condition, int priority) {
        for (WorkflowTransition transition : existing) {
            if (Objects.equals(transition.getId(), excludedId)) {
                continue;
            }
            if (transition.getSourceStepId().equals(sourceId) && transition.getPriority() == priority) {
                throw conflict("TRANSITION_PRIORITY_CONFLICT",
                        "Transition priorities must be unique for each source step.");
            }
            if (transition.getSourceStepId().equals(sourceId) && transition.getTargetStepId().equals(targetId)
                    && Objects.equals(transition.getConditionExpression(), condition)) {
                throw conflict("DUPLICATE_TRANSITION", "A matching transition already exists in this version.");
            }
        }
    }

    private WorkflowTransitionResponse toResponse(WorkflowTransition transition, UUID tenantId, UUID versionId) {
        Map<UUID, WorkflowStep> steps = new HashMap<>();
        stepRepository.findByTenantIdAndWorkflowVersionIdOrderByStepKey(tenantId, versionId)
                .forEach(step -> steps.put(step.getId(), step));
        WorkflowStep source = steps.get(transition.getSourceStepId());
        WorkflowStep target = steps.get(transition.getTargetStepId());
        return new WorkflowTransitionResponse(transition.getId(), transition.getSourceStepId(), source.getStepKey(),
                transition.getTargetStepId(), target.getStepKey(), transition.getConditionExpression(),
                transition.getPriority(), transition.getCreatedAt());
    }

    private static void requireDraft(WorkflowVersion version) {
        if (version.getStatus() != WorkflowVersionStatus.DRAFT) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_NOT_EDITABLE",
                    "Only draft workflow versions can be changed.");
        }
    }

    private static void requireNotArchived(WorkflowDefinition definition) {
        if (definition.getStatus() == WorkflowStatus.ARCHIVED) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_ARCHIVED",
                    "The workflow must be activated before its transitions can be changed.");
        }
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested transition was not found.");
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static ApiException conflict(String code, String message, Exception cause) {
        return new ApiException(HttpStatus.CONFLICT, code, message, cause);
    }
}
