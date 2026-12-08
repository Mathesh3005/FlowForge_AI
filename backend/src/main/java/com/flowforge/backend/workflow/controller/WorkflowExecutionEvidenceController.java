package com.flowforge.backend.workflow.controller;

import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.workflow.dto.WorkflowExecutionEvidenceResponse;
import com.flowforge.backend.workflow.service.WorkflowExecutionEvidenceService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/workflow-instances")
public class WorkflowExecutionEvidenceController {

    private final WorkflowExecutionEvidenceService evidenceService;

    public WorkflowExecutionEvidenceController(WorkflowExecutionEvidenceService evidenceService) {
        this.evidenceService = evidenceService;
    }

    @GetMapping("/{instanceId}/steps")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_RUN_READ')")
    public WorkflowExecutionEvidenceResponse getSteps(@PathVariable UUID tenantId, @PathVariable UUID instanceId,
                                                       @AuthenticationPrincipal IdentityPrincipal principal) {
        return evidenceService.getStepEvidence(principal.getUserId(), tenantId, instanceId);
    }
}
