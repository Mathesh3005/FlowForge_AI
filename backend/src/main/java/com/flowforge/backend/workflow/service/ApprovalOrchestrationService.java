package com.flowforge.backend.workflow.service;

import com.flowforge.backend.audit.service.AuditEventService;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.rbac.repository.MembershipRoleRepository;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.workflow.dto.ApprovalDecisionResponse;
import com.flowforge.backend.workflow.dto.ApprovalTaskResponse;
import com.flowforge.backend.workflow.entity.ApprovalDecision;
import com.flowforge.backend.workflow.entity.ApprovalDecisionType;
import com.flowforge.backend.workflow.entity.ApprovalTask;
import com.flowforge.backend.workflow.entity.ApprovalTaskStatus;
import com.flowforge.backend.workflow.entity.StepExecution;
import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.entity.WorkflowStep;
import com.flowforge.backend.workflow.entity.WorkflowStepType;
import com.flowforge.backend.workflow.entity.WorkflowTransition;
import com.flowforge.backend.workflow.repository.ApprovalDecisionRepository;
import com.flowforge.backend.workflow.repository.ApprovalTaskRepository;
import com.flowforge.backend.workflow.repository.StepExecutionRepository;
import com.flowforge.backend.workflow.repository.WorkflowInstanceRepository;
import com.flowforge.backend.workflow.repository.WorkflowStepRepository;
import com.flowforge.backend.workflow.repository.WorkflowTransitionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ApprovalOrchestrationService {

    private static final String NO_ROLE = "__NO_APPROVAL_ROLE__";

    private final ApprovalTaskRepository approvalTaskRepository;
    private final ApprovalDecisionRepository approvalDecisionRepository;
    private final StepExecutionRepository stepExecutionRepository;
    private final WorkflowInstanceRepository workflowInstanceRepository;
    private final WorkflowStepRepository workflowStepRepository;
    private final WorkflowTransitionRepository workflowTransitionRepository;
    private final TenantAccessService tenantAccessService;
    private final RbacService rbacService;
    private final MembershipRoleRepository membershipRoleRepository;
    private final AuditEventService auditEventService;

    public ApprovalOrchestrationService(ApprovalTaskRepository approvalTaskRepository,
                                        ApprovalDecisionRepository approvalDecisionRepository,
                                        StepExecutionRepository stepExecutionRepository,
                                        WorkflowInstanceRepository workflowInstanceRepository,
                                        WorkflowStepRepository workflowStepRepository,
                                        WorkflowTransitionRepository workflowTransitionRepository,
                                        TenantAccessService tenantAccessService, RbacService rbacService,
                                        MembershipRoleRepository membershipRoleRepository,
                                        AuditEventService auditEventService) {
        this.approvalTaskRepository = approvalTaskRepository;
        this.approvalDecisionRepository = approvalDecisionRepository;
        this.stepExecutionRepository = stepExecutionRepository;
        this.workflowInstanceRepository = workflowInstanceRepository;
        this.workflowStepRepository = workflowStepRepository;
        this.workflowTransitionRepository = workflowTransitionRepository;
        this.tenantAccessService = tenantAccessService;
        this.rbacService = rbacService;
        this.membershipRoleRepository = membershipRoleRepository;
        this.auditEventService = auditEventService;
    }

    @Transactional(readOnly = true)
    public PageResponse<ApprovalTaskResponse> listMyPending(UUID userId, UUID tenantId, int page, int size) {
        TenantMembership membership = requirePermission(userId, tenantId, "APPROVAL_TASK_READ");
        validatePage(page, size);
        List<String> roles = membershipRoleRepository.findRoleCodes(tenantId, membership.getId());
        return PageResponse.from(approvalTaskRepository.findInbox(tenantId, ApprovalTaskStatus.PENDING,
                        membership.getId(), roles.isEmpty() ? List.of(NO_ROLE) : roles,
                        PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "createdAt")))
                .map(this::toTaskResponse));
    }

    @Transactional(readOnly = true)
    public ApprovalTaskResponse getTask(UUID userId, UUID tenantId, UUID taskId) {
        TenantMembership membership = requirePermission(userId, tenantId, "APPROVAL_TASK_READ");
        ApprovalTask task = findTask(tenantId, taskId);
        requireAssignee(task, membership);
        return toTaskResponse(task);
    }

    @Transactional(readOnly = true)
    public List<ApprovalDecisionResponse> history(UUID userId, UUID tenantId, UUID taskId) {
        TenantMembership membership = requirePermission(userId, tenantId, "APPROVAL_TASK_READ");
        ApprovalTask task = findTask(tenantId, taskId);
        requireAssignee(task, membership);
        return approvalDecisionRepository.findByTenantIdAndApprovalTaskIdOrderByDecidedAtAsc(tenantId, taskId)
                .stream().map(ApprovalOrchestrationService::toDecisionResponse).toList();
    }

    @Transactional
    public ApprovalTaskResponse decide(UUID userId, UUID tenantId, UUID taskId,
                                       ApprovalDecisionType decisionType, String comment) {
        TenantMembership actor = requirePermission(userId, tenantId, "APPROVAL_DECIDE");
        ApprovalTask snapshot = findTask(tenantId, taskId);
        StepExecution executionSnapshot = stepExecutionRepository.findByTenantIdAndId(tenantId,
                        snapshot.getStepExecutionId())
                .orElseThrow(ApprovalOrchestrationService::notFound);
        WorkflowInstance instance = workflowInstanceRepository.findForUpdate(tenantId,
                        executionSnapshot.getWorkflowInstanceId())
                .orElseThrow(ApprovalOrchestrationService::notFound);
        ApprovalTask task = approvalTaskRepository.findForUpdate(tenantId, taskId)
                .orElseThrow(ApprovalOrchestrationService::notFound);
        StepExecution execution = stepExecutionRepository.findForUpdate(tenantId, task.getStepExecutionId())
                .orElseThrow(ApprovalOrchestrationService::notFound);

        requireAssignee(task, actor);
        if (task.getStatus() != ApprovalTaskStatus.PENDING
                || execution.getStatus() != com.flowforge.backend.workflow.entity.StepExecutionStatus.WAITING
                || instance.getStatus() != com.flowforge.backend.workflow.entity.WorkflowInstanceStatus.WAITING_FOR_APPROVAL) {
            throw new ApiException(HttpStatus.CONFLICT, "APPROVAL_TASK_NOT_PENDING",
                    "The approval task is no longer available for a decision.");
        }
        WorkflowStep approvalStep = workflowStepRepository.findByTenantIdAndWorkflowVersionIdAndId(tenantId,
                        execution.getWorkflowVersionId(), execution.getWorkflowStepId())
                .orElseThrow(ApprovalOrchestrationService::notFound);
        if (approvalStep.getType() != WorkflowStepType.APPROVAL) {
            throw new ApiException(HttpStatus.CONFLICT, "APPROVAL_STEP_INVALID",
                    "The approval task is not linked to an approval step.");
        }
        boolean selfApprovalAllowed = Boolean.TRUE.equals(approvalStep.getConfiguration().get("selfApprovalAllowed"));
        if (!selfApprovalAllowed && instance.getRequestedByMembershipId().equals(actor.getId())) {
            throw forbidden();
        }

        Instant now = Instant.now();
        task.decide(decisionType, now);
        approvalDecisionRepository.save(new ApprovalDecision(tenantId, taskId, actor.getId(), decisionType,
                normalizeComment(comment), now));
        if (decisionType == ApprovalDecisionType.APPROVED) {
            WorkflowTransition transition = approvalContinuation(execution);
            execution.approveAfterApproval(Map.of("decision", decisionType.name()), now);
            instance.resumeAfterApproval();
            stepExecutionRepository.save(new StepExecution(tenantId, instance.getId(), instance.getWorkflowVersionId(),
                    transition.getTargetStepId(), instance.getContextData()));
        } else {
            execution.rejectAfterApproval(now);
            instance.fail(now);
            auditEventService.recordUserEvent(tenantId, userId, actor.getId(), "WORKFLOW_EXECUTION_FAILED",
                    "WORKFLOW_EXECUTION", instance.getId(), Map.of("outcome", "FAILED"));
        }
        auditEventService.recordUserEvent(tenantId, userId, actor.getId(), "APPROVAL_DECIDED",
                "APPROVAL_TASK", taskId, Map.of("decision", decisionType.name()));
        return toTaskResponse(task);
    }

    private WorkflowTransition approvalContinuation(StepExecution execution) {
        List<WorkflowTransition> transitions = workflowTransitionRepository
                .findByTenantIdAndWorkflowVersionIdAndSourceStepIdOrderByPriorityAsc(execution.getTenantId(),
                        execution.getWorkflowVersionId(), execution.getWorkflowStepId());
        if (transitions.size() != 1 || transitions.getFirst().getConditionExpression() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "APPROVAL_ROUTE_INVALID",
                    "The approval step does not have one valid continuation.");
        }
        return transitions.getFirst();
    }

    private ApprovalTaskResponse toTaskResponse(ApprovalTask task) {
        StepExecution execution = stepExecutionRepository.findByTenantIdAndId(task.getTenantId(), task.getStepExecutionId())
                .orElseThrow(ApprovalOrchestrationService::notFound);
        WorkflowInstance instance = workflowInstanceRepository.findByTenantIdAndId(task.getTenantId(),
                        execution.getWorkflowInstanceId())
                .orElseThrow(ApprovalOrchestrationService::notFound);
        return new ApprovalTaskResponse(task.getId(), task.getTenantId(), instance.getId(), task.getStepExecutionId(),
                instance.getWorkflowDefinitionId(), instance.getWorkflowVersionId(), instance.getRequestedByMembershipId(),
                task.getAssignedToMembershipId(), task.getAssignedRoleCode(), task.getStatus(), task.getDueAt(),
                task.getCreatedAt(), task.getDecidedAt());
    }

    private void requireAssignee(ApprovalTask task, TenantMembership membership) {
        boolean directlyAssigned = membership.getId().equals(task.getAssignedToMembershipId());
        boolean roleAssigned = task.getAssignedRoleCode() != null
                && membershipRoleRepository.countMembershipRole(task.getTenantId(), membership.getId(),
                task.getAssignedRoleCode()) > 0;
        if (!directlyAssigned && !roleAssigned) {
            throw forbidden();
        }
    }

    private ApprovalTask findTask(UUID tenantId, UUID taskId) {
        return approvalTaskRepository.findByTenantIdAndId(tenantId, taskId)
                .orElseThrow(ApprovalOrchestrationService::notFound);
    }

    private TenantMembership requirePermission(UUID userId, UUID tenantId, String permission) {
        TenantMembership membership = tenantAccessService.requireActiveTenantMembership(userId, tenantId);
        rbacService.requirePermission(userId, tenantId, permission);
        return membership;
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE",
                    "Page must be non-negative and size must be between 1 and 100.");
        }
    }

    private static String normalizeComment(String comment) {
        if (comment == null || comment.isBlank()) return null;
        return comment.trim();
    }

    private static ApprovalDecisionResponse toDecisionResponse(ApprovalDecision decision) {
        return new ApprovalDecisionResponse(decision.getId(), decision.getApprovalTaskId(),
                decision.getDecidedByMembershipId(), decision.getDecision(), decision.getComment(), decision.getDecidedAt());
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested approval task was not found.");
    }

    private static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "APPROVAL_NOT_ASSIGNED",
                "The approval task is not assigned to the current membership.");
    }
}
