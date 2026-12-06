package com.flowforge.backend.workflow.controller;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.workflow.dto.ApprovalDecisionRequest;
import com.flowforge.backend.workflow.dto.ApprovalDecisionResponse;
import com.flowforge.backend.workflow.dto.ApprovalTaskResponse;
import com.flowforge.backend.workflow.entity.ApprovalDecisionType;
import com.flowforge.backend.workflow.service.ApprovalOrchestrationService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/approval-tasks")
public class ApprovalTaskController {

    private final ApprovalOrchestrationService approvalService;

    public ApprovalTaskController(ApprovalOrchestrationService approvalService) {
        this.approvalService = approvalService;
    }

    @GetMapping
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'APPROVAL_TASK_READ')")
    public PageResponse<ApprovalTaskResponse> listMyPending(@PathVariable UUID tenantId,
                                                            @RequestParam(defaultValue = "0") int page,
                                                            @RequestParam(defaultValue = "20") int size,
                                                            @AuthenticationPrincipal IdentityPrincipal principal) {
        return approvalService.listMyPending(principal.getUserId(), tenantId, page, size);
    }

    @GetMapping("/{taskId}")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'APPROVAL_TASK_READ')")
    public ApprovalTaskResponse get(@PathVariable UUID tenantId, @PathVariable UUID taskId,
                                    @AuthenticationPrincipal IdentityPrincipal principal) {
        return approvalService.getTask(principal.getUserId(), tenantId, taskId);
    }

    @GetMapping("/{taskId}/decisions")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'APPROVAL_TASK_READ')")
    public List<ApprovalDecisionResponse> history(@PathVariable UUID tenantId, @PathVariable UUID taskId,
                                                  @AuthenticationPrincipal IdentityPrincipal principal) {
        return approvalService.history(principal.getUserId(), tenantId, taskId);
    }

    @PostMapping("/{taskId}/approve")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'APPROVAL_DECIDE')")
    public ApprovalTaskResponse approve(@PathVariable UUID tenantId, @PathVariable UUID taskId,
                                        @Valid @RequestBody ApprovalDecisionRequest request,
                                        @AuthenticationPrincipal IdentityPrincipal principal) {
        return approvalService.decide(principal.getUserId(), tenantId, taskId,
                ApprovalDecisionType.APPROVED, request.comment());
    }

    @PostMapping("/{taskId}/reject")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'APPROVAL_DECIDE')")
    public ApprovalTaskResponse reject(@PathVariable UUID tenantId, @PathVariable UUID taskId,
                                       @Valid @RequestBody ApprovalDecisionRequest request,
                                       @AuthenticationPrincipal IdentityPrincipal principal) {
        return approvalService.decide(principal.getUserId(), tenantId, taskId,
                ApprovalDecisionType.REJECTED, request.comment());
    }
}
