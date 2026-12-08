package com.flowforge.backend.workflow.controller;

import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsFilter;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse;
import com.flowforge.backend.workflow.service.WorkflowAnalyticsService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/workflows/{workflowId}")
public class WorkflowAnalyticsController {

    private final WorkflowAnalyticsService analyticsService;

    public WorkflowAnalyticsController(WorkflowAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/analytics")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_RUN_READ')")
    public WorkflowAnalyticsResponse getAnalytics(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                                   @RequestParam(required = false) Instant from,
                                                   @RequestParam(required = false) Instant to,
                                                   @RequestParam(required = false) UUID versionId,
                                                   @RequestParam(defaultValue = "0") Integer page,
                                                   @RequestParam(defaultValue = "20") Integer size,
                                                   @AuthenticationPrincipal IdentityPrincipal principal) {
        return analyticsService.getMetrics(principal.getUserId(), tenantId, workflowId,
                new WorkflowAnalyticsFilter(from, to, versionId, page, size));
    }
}
