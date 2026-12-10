package com.flowforge.backend.workflow.service;

import com.flowforge.backend.audit.service.AuditEventService;

import com.flowforge.backend.employee.entity.Employee;
import com.flowforge.backend.employee.entity.EmploymentStatus;
import com.flowforge.backend.employee.repository.EmployeeRepository;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.rbac.repository.RoleRepository;
import com.flowforge.backend.workflow.entity.ApprovalTask;
import com.flowforge.backend.workflow.entity.StepAttempt;
import com.flowforge.backend.workflow.entity.StepExecution;
import com.flowforge.backend.workflow.entity.WorkflowFailureClassification;
import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;
import com.flowforge.backend.workflow.repository.ApprovalTaskRepository;
import com.flowforge.backend.workflow.repository.StepAttemptRepository;
import com.flowforge.backend.workflow.repository.StepExecutionRepository;
import com.flowforge.backend.workflow.repository.WorkflowInstanceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class WorkflowExecutionFinalizer {

    private final WorkflowInstanceRepository workflowInstanceRepository;
    private final StepExecutionRepository stepExecutionRepository;
    private final StepAttemptRepository stepAttemptRepository;
    private final WorkflowRetryPolicy retryPolicy;
    private final ApprovalTaskRepository approvalTaskRepository;
    private final EmployeeRepository employeeRepository;
    private final MembershipRepository membershipRepository;
    private final RoleRepository roleRepository;
    private final AuditEventService auditEventService;

    public WorkflowExecutionFinalizer(WorkflowInstanceRepository workflowInstanceRepository,
                                      StepExecutionRepository stepExecutionRepository,
                                      StepAttemptRepository stepAttemptRepository,
                                      WorkflowRetryPolicy retryPolicy,
                                      ApprovalTaskRepository approvalTaskRepository,
                                      EmployeeRepository employeeRepository,
                                      MembershipRepository membershipRepository,
                                      RoleRepository roleRepository, AuditEventService auditEventService) {
        this.workflowInstanceRepository = workflowInstanceRepository;
        this.stepExecutionRepository = stepExecutionRepository;
        this.stepAttemptRepository = stepAttemptRepository;
        this.retryPolicy = retryPolicy;
        this.approvalTaskRepository = approvalTaskRepository;
        this.employeeRepository = employeeRepository;
        this.membershipRepository = membershipRepository;
        this.roleRepository = roleRepository;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public boolean finalizeResult(WorkflowExecutionClaim claim, StepProcessingResult result) {
        WorkflowInstance instance = workflowInstanceRepository.findForUpdate(claim.tenantId(), claim.instanceId())
                .orElse(null);
        if (instance == null) return false;
        StepExecution execution = stepExecutionRepository.findForUpdate(claim.tenantId(), claim.executionId())
                .orElse(null);
        if (execution == null || !hasCurrentLease(instance, execution, claim, Instant.now())) return false;

        Instant now = Instant.now();
        StepAttempt attempt = stepAttemptRepository.findByTenantIdAndStepExecutionIdAndAttemptNumber(
                        claim.tenantId(), claim.executionId(), claim.attemptNumber())
                .orElseThrow(() -> new WorkflowExecutionException("STEP_ATTEMPT_NOT_FOUND",
                        "The claimed step attempt no longer exists."));
        if (!result.successful()) {
            attempt.fail(result.errorCode(), result.errorMessage(),
                    WorkflowFailureClassification.classify(result.errorCode(), result.retryable()),
                    result.retryable(), now);
            if (result.retryable() && execution.getAttemptCount() < retryPolicy.maxAttempts()) {
                execution.retry(claim.leaseToken(), result.errorCode(), result.errorMessage(),
                        retryPolicy.nextAvailableAt(claim.attemptNumber(), now), now);
            } else {
                String errorCode = result.retryable() ? "RETRY_EXHAUSTED" : result.errorCode();
                String errorMessage = result.retryable()
                        ? "The maximum number of execution attempts was reached."
                        : result.errorMessage();
                execution.fail(claim.leaseToken(), errorCode, errorMessage, now);
                instance.fail(now);
                recordTerminalEvent(instance, "WORKFLOW_EXECUTION_FAILED", "FAILED");
            }
            return true;
        }

        if (result.awaitingApproval()) {
            if (claim.stepType() != com.flowforge.backend.workflow.entity.WorkflowStepType.APPROVAL) {
                throw new WorkflowExecutionException("INVALID_EXECUTION_RESULT",
                        "Only an approval step can create an approval task.");
            }
            ApprovalTask task;
            try {
                task = createApprovalTask(claim, instance, result.approvalConfiguration());
            } catch (WorkflowExecutionException exception) {
                attempt.fail(exception.getCode(), exception.getMessage(), now);
                execution.fail(claim.leaseToken(), exception.getCode(), exception.getMessage(), now);
                instance.fail(now);
                recordTerminalEvent(instance, "WORKFLOW_EXECUTION_FAILED", "FAILED");
                return true;
            }
            attempt.succeed(result.resultSummary(), now);
            execution.waitForApproval(claim.leaseToken(), now);
            instance.waitForApproval();
            approvalTaskRepository.save(task);
            return true;
        }

        if (result.complete() == (result.nextStepId() != null)) {
            throw new WorkflowExecutionException("INVALID_EXECUTION_RESULT",
                    "The step result must either complete the workflow or schedule one next step.");
        }
        execution.succeed(claim.leaseToken(), result.resultSummary(), now);
        attempt.succeed(result.resultSummary(), now);
        instance.updateContext(result.contextData());
        if (result.complete()) {
            instance.complete(result.contextData(), now);
            recordTerminalEvent(instance, "WORKFLOW_EXECUTION_COMPLETED", "SUCCEEDED");
        } else {
            stepExecutionRepository.save(new StepExecution(claim.tenantId(), claim.instanceId(), claim.versionId(),
                    result.nextStepId(), result.contextData()));
        }
        return true;
    }

    private ApprovalTask createApprovalTask(WorkflowExecutionClaim claim, WorkflowInstance instance,
                                            java.util.Map<String, Object> configuration) {
        Object strategy = configuration.get("assigneeStrategy");
        boolean selfApprovalAllowed = Boolean.TRUE.equals(configuration.get("selfApprovalAllowed"));
        if ("ROLE".equals(strategy)) {
            Object configuredRole = configuration.get("roleCode");
            if (!(configuredRole instanceof String roleCode)
                    || !roleRepository.existsByTenantIdAndCode(claim.tenantId(), roleCode)) {
                throw new WorkflowExecutionException("APPROVAL_ROLE_INVALID",
                        "The configured approval role is unavailable in this tenant.");
            }
            return new ApprovalTask(claim.tenantId(), claim.executionId(), null, roleCode, null);
        }
        if (!"REQUESTER_MANAGER".equals(strategy)) {
            throw new WorkflowExecutionException("APPROVAL_CONFIGURATION_INVALID",
                    "The approval assignment configuration is invalid.");
        }
        Employee requester = employeeRepository.findByTenantIdAndMembershipId(claim.tenantId(),
                        instance.getRequestedByMembershipId())
                .filter(employee -> employee.getEmploymentStatus() == EmploymentStatus.ACTIVE)
                .orElseThrow(() -> new WorkflowExecutionException("APPROVER_NOT_FOUND",
                        "An active requester employee record is required for manager approval."));
        if (requester.getManagerEmployeeId() == null) {
            throw new WorkflowExecutionException("APPROVER_NOT_FOUND",
                    "The requester does not have an assigned manager.");
        }
        Employee manager = employeeRepository.findByTenantIdAndId(claim.tenantId(), requester.getManagerEmployeeId())
                .filter(employee -> employee.getEmploymentStatus() == EmploymentStatus.ACTIVE)
                .orElseThrow(() -> new WorkflowExecutionException("APPROVER_NOT_FOUND",
                        "The requester's manager is not active in this tenant."));
        TenantMembership membership = membershipRepository.findByTenantIdAndId(claim.tenantId(), manager.getMembershipId())
                .filter(candidate -> candidate.getStatus() == MembershipStatus.ACTIVE)
                .orElseThrow(() -> new WorkflowExecutionException("APPROVER_NOT_FOUND",
                        "The requester's manager does not have an active tenant membership."));
        if (!selfApprovalAllowed && membership.getId().equals(instance.getRequestedByMembershipId())) {
            throw new WorkflowExecutionException("SELF_APPROVAL_NOT_ALLOWED",
                    "The requester cannot be assigned to approve their own workflow.");
        }
        return new ApprovalTask(claim.tenantId(), claim.executionId(), membership.getId(), null, null);
    }

    private void recordTerminalEvent(WorkflowInstance instance, String eventType, String outcome) {
        TenantMembership actor = membershipRepository.findByTenantIdAndId(instance.getTenantId(),
                        instance.getRequestedByMembershipId())
                .orElseThrow(() -> new IllegalStateException("Workflow requester membership was not found."));
        auditEventService.recordUserEvent(instance.getTenantId(), actor.getUserId(), actor.getId(), eventType,
                "WORKFLOW_EXECUTION", instance.getId(), java.util.Map.of("outcome", outcome));
    }

    private static boolean hasCurrentLease(WorkflowInstance instance, StepExecution execution,
                                           WorkflowExecutionClaim claim, Instant now) {
        return instance.getStatus() == WorkflowInstanceStatus.RUNNING
                && execution.getWorkflowInstanceId().equals(claim.instanceId())
                && execution.getWorkflowVersionId().equals(claim.versionId())
                && execution.getWorkflowStepId().equals(claim.stepId())
                && execution.getLeaseToken() != null && execution.getLeaseToken().equals(claim.leaseToken())
                && execution.getLeaseExpiresAt() != null && execution.getLeaseExpiresAt().isAfter(now);
    }
}
