package com.flowforge.backend.workflow.service;

import com.flowforge.backend.audit.service.AuditEventService;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.workflow.dto.StartWorkflowRequest;
import com.flowforge.backend.workflow.dto.WorkflowInstanceDetailResponse;
import com.flowforge.backend.workflow.dto.WorkflowInstanceStatusCountResponse;
import com.flowforge.backend.workflow.dto.WorkflowInstanceSummaryResponse;
import com.flowforge.backend.workflow.entity.ApprovalTaskStatus;
import com.flowforge.backend.workflow.entity.StepAttemptStatus;
import com.flowforge.backend.workflow.entity.StepExecutionStatus;
import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;
import com.flowforge.backend.workflow.repository.ApprovalTaskRepository;
import com.flowforge.backend.workflow.repository.StepAttemptRepository;
import com.flowforge.backend.workflow.repository.StepExecutionRepository;
import com.flowforge.backend.workflow.repository.WorkflowInstanceRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WorkflowInstanceService {

    private final WorkflowInstanceRepository instanceRepository;
    private final StepExecutionRepository stepExecutionRepository;
    private final StepAttemptRepository stepAttemptRepository;
    private final ApprovalTaskRepository approvalTaskRepository;
    private final TenantAccessService tenantAccessService;
    private final RbacService rbacService;
    private final WorkflowInstanceCreationService creationService;
    private final AuditEventService auditEventService;

    public WorkflowInstanceService(WorkflowInstanceRepository instanceRepository,
                                   StepExecutionRepository stepExecutionRepository,
                                   StepAttemptRepository stepAttemptRepository,
                                   ApprovalTaskRepository approvalTaskRepository,
                                   TenantAccessService tenantAccessService, RbacService rbacService,
                                   WorkflowInstanceCreationService creationService,
                                   AuditEventService auditEventService) {
        this.instanceRepository = instanceRepository;
        this.stepExecutionRepository = stepExecutionRepository;
        this.stepAttemptRepository = stepAttemptRepository;
        this.approvalTaskRepository = approvalTaskRepository;
        this.tenantAccessService = tenantAccessService;
        this.rbacService = rbacService;
        this.creationService = creationService;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public StartResult start(UUID userId, UUID tenantId, String idempotencyKey, StartWorkflowRequest request) {
        TenantMembership requester = requirePermission(userId, tenantId, "WORKFLOW_EXECUTE");
        boolean canReadPayload = rbacService.hasPermission(userId, tenantId, "WORKFLOW_RUN_PAYLOAD_READ");
        String key = normalizeIdempotencyKey(idempotencyKey);
        WorkflowInstance existing = findExisting(tenantId, requester.getId(), key);
        if (existing != null) {
            requireSameRequest(existing, request);
            recordPayloadAccess(tenantId, userId, requester, existing, canReadPayload);
            return new StartResult(toDetail(existing, canReadPayload), false);
        }

        try {
            WorkflowInstanceCreationService.CreationResult result = creationService.create(tenantId, request.workflowId(),
                    userId, requester.getId(), key, request, canReadPayload);
            return new StartResult(toDetail(result.instance(), canReadPayload), result.created());
        } catch (DataIntegrityViolationException exception) {
            WorkflowInstance concurrent = findExisting(tenantId, requester.getId(), key);
            if (concurrent == null) {
                throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_START_CONFLICT",
                        "The workflow could not be started with these details.", exception);
            }
            requireSameRequest(concurrent, request);
            recordPayloadAccess(tenantId, userId, requester, concurrent, canReadPayload);
            return new StartResult(toDetail(concurrent, canReadPayload), false);
        }
    }

    @Transactional
    public WorkflowInstanceDetailResponse get(UUID userId, UUID tenantId, UUID instanceId) {
        TenantMembership actor = requirePermission(userId, tenantId, "WORKFLOW_RUN_READ");
        boolean canReadPayload = rbacService.hasPermission(userId, tenantId, "WORKFLOW_RUN_PAYLOAD_READ");
        WorkflowInstance instance = instanceRepository.findByTenantIdAndId(tenantId, instanceId)
                .orElseThrow(WorkflowInstanceService::notFound);
        recordPayloadAccess(tenantId, userId, actor, instance, canReadPayload);
        return toDetail(instance, canReadPayload);
    }

    @Transactional
    public WorkflowInstanceDetailResponse cancel(UUID userId, UUID tenantId, UUID instanceId) {
        TenantMembership actor = requirePermission(userId, tenantId, "WORKFLOW_RUN_CANCEL");
        boolean canReadPayload = rbacService.hasPermission(userId, tenantId, "WORKFLOW_RUN_PAYLOAD_READ");
        WorkflowInstance instance = instanceRepository.findForUpdate(tenantId, instanceId)
                .orElseThrow(WorkflowInstanceService::notFound);
        Instant now = Instant.now();
        try {
            instance.cancel(now);
        } catch (IllegalStateException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_INSTANCE_NOT_CANCELLABLE",
                    "Only active workflow instances can be cancelled.");
        }
        stepExecutionRepository.findForUpdateByTenantIdAndWorkflowInstanceIdOrderByCreatedAtAsc(tenantId, instanceId)
                .forEach(step -> {
                    approvalTaskRepository.findByTenantIdAndStepExecutionId(tenantId, step.getId())
                            .ifPresent(task -> approvalTaskRepository.findForUpdate(tenantId, task.getId())
                                    .filter(lockedTask -> lockedTask.getStatus() == ApprovalTaskStatus.PENDING)
                                    .ifPresent(lockedTask -> lockedTask.cancel(now)));
                    if (step.getStatus() == StepExecutionStatus.RUNNING) {
                        stepAttemptRepository.findByTenantIdAndStepExecutionIdAndAttemptNumber(tenantId, step.getId(),
                                        step.getAttemptCount())
                                .filter(attempt -> attempt.getStatus() == StepAttemptStatus.RUNNING)
                                .ifPresent(attempt -> attempt.cancel(now));
                    }
                    step.cancel(now);
                });
        instanceRepository.save(instance);
        auditEventService.recordUserEvent(tenantId, userId, actor.getId(), "WORKFLOW_EXECUTION_CANCELLED",
                "WORKFLOW_EXECUTION", instanceId, Map.of("status", instance.getStatus().name()));
        recordPayloadAccess(tenantId, userId, actor, instance, canReadPayload);
        return toDetail(instance, canReadPayload);
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkflowInstanceSummaryResponse> list(UUID userId, UUID tenantId,
                                                               WorkflowInstanceStatus status, UUID workflowId,
                                                               int page, int size) {
        requirePermission(userId, tenantId, "WORKFLOW_RUN_READ");
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE",
                    "Page must be non-negative and size must be between 1 and 100.");
        }
        return PageResponse.from(instanceRepository.search(tenantId, status, workflowId, null,
                        PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(WorkflowInstanceService::toSummary));
    }

    @Transactional(readOnly = true)
    public List<WorkflowInstanceStatusCountResponse> statusCounts(UUID userId, UUID tenantId) {
        requirePermission(userId, tenantId, "WORKFLOW_RUN_READ");
        Map<WorkflowInstanceStatus, Long> counts = new EnumMap<>(WorkflowInstanceStatus.class);
        instanceRepository.countStatusesByTenantId(tenantId)
                .forEach(row -> counts.put(row.getStatus(), row.getCount()));
        return Arrays.stream(WorkflowInstanceStatus.values())
                .map(status -> new WorkflowInstanceStatusCountResponse(status, counts.getOrDefault(status, 0L)))
                .toList();
    }

    private WorkflowInstance findExisting(UUID tenantId, UUID membershipId, String key) {
        return instanceRepository.findByTenantIdAndRequestedByMembershipIdAndIdempotencyKey(tenantId, membershipId,
                key).orElse(null);
    }

    private static void requireSameRequest(WorkflowInstance existing, StartWorkflowRequest request) {
        if (!existing.getWorkflowDefinitionId().equals(request.workflowId())
                || !existing.getInputData().equals(request.inputData())) {
            throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                    "The idempotency key was already used for a different request.");
        }
    }

    private TenantMembership requirePermission(UUID userId, UUID tenantId, String permission) {
        TenantMembership membership = tenantAccessService.requireActiveTenantMembership(userId, tenantId);
        rbacService.requirePermission(userId, tenantId, permission);
        return membership;
    }

    private void recordPayloadAccess(UUID tenantId, UUID actorUserId, TenantMembership actor,
                                     WorkflowInstance instance, boolean canReadPayload) {
        if (canReadPayload) {
            auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(),
                    "WORKFLOW_EXECUTION_PAYLOAD_ACCESSED", "WORKFLOW_EXECUTION", instance.getId(),
                    Map.of("accessType", "PAYLOAD_READ"));
        }
    }

    private static String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.length() > 160) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY",
                    "An idempotency key of 1 to 160 characters is required.");
        }
        return key;
    }

    private static WorkflowInstanceDetailResponse toDetail(WorkflowInstance instance, boolean includePayload) {
        return new WorkflowInstanceDetailResponse(instance.getId(), instance.getTenantId(),
                instance.getWorkflowDefinitionId(), instance.getWorkflowVersionId(), instance.getRequestedByMembershipId(),
                instance.getStatus(), includePayload ? instance.getInputData() : null,
                includePayload ? instance.getContextData() : null,
                includePayload ? instance.getOutputData() : null, instance.getCorrelationId(),
                instance.getStartedAt(), instance.getCompletedAt(), instance.getCreatedAt(), instance.getUpdatedAt());
    }

    private static WorkflowInstanceSummaryResponse toSummary(WorkflowInstance instance) {
        return new WorkflowInstanceSummaryResponse(instance.getId(), instance.getTenantId(),
                instance.getWorkflowDefinitionId(), instance.getWorkflowVersionId(),
                instance.getRequestedByMembershipId(), instance.getStatus(), instance.getStartedAt(),
                instance.getCompletedAt(), instance.getCreatedAt(), instance.getUpdatedAt());
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested workflow instance was not found.");
    }

    public record StartResult(WorkflowInstanceDetailResponse instance, boolean created) { }
}
