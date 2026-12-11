package com.flowforge.backend.workflow.controller;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.workflow.dto.StartWorkflowRequest;
import com.flowforge.backend.workflow.dto.WorkflowInstanceDetailResponse;
import com.flowforge.backend.workflow.dto.WorkflowInstanceStatusCountResponse;
import com.flowforge.backend.workflow.dto.WorkflowInstanceSummaryResponse;
import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;
import com.flowforge.backend.workflow.service.WorkflowInstanceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/workflow-instances")
public class WorkflowInstanceController {

    private final WorkflowInstanceService instanceService;

    public WorkflowInstanceController(WorkflowInstanceService instanceService) {
        this.instanceService = instanceService;
    }

    @PostMapping
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_EXECUTE')")
    public ResponseEntity<WorkflowInstanceDetailResponse> start(
            @PathVariable UUID tenantId,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody StartWorkflowRequest request,
            @AuthenticationPrincipal IdentityPrincipal principal) {
        WorkflowInstanceService.StartResult result = instanceService.start(principal.getUserId(), tenantId,
                idempotencyKey, request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.instance());
    }

    @GetMapping
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_RUN_READ')")
    public PageResponse<WorkflowInstanceSummaryResponse> list(
            @PathVariable UUID tenantId,
            @RequestParam(required = false) WorkflowInstanceStatus status,
            @RequestParam(required = false) UUID workflowId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal IdentityPrincipal principal) {
        return instanceService.list(principal.getUserId(), tenantId, status, workflowId, page, size);
    }

    @GetMapping("/status-counts")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_RUN_READ')")
    public List<WorkflowInstanceStatusCountResponse> statusCounts(
            @PathVariable UUID tenantId,
            @AuthenticationPrincipal IdentityPrincipal principal) {
        return instanceService.statusCounts(principal.getUserId(), tenantId);
    }

    @GetMapping("/{instanceId}")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_RUN_READ')")
    public WorkflowInstanceDetailResponse get(@PathVariable UUID tenantId, @PathVariable UUID instanceId,
                                              @AuthenticationPrincipal IdentityPrincipal principal) {
        return instanceService.get(principal.getUserId(), tenantId, instanceId);
    }

    @PostMapping("/{instanceId}/cancel")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_RUN_CANCEL')")
    public WorkflowInstanceDetailResponse cancel(@PathVariable UUID tenantId, @PathVariable UUID instanceId,
                                                 @AuthenticationPrincipal IdentityPrincipal principal) {
        return instanceService.cancel(principal.getUserId(), tenantId, instanceId);
    }
}
