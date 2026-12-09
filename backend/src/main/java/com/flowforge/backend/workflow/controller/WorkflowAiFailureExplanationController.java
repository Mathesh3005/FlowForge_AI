package com.flowforge.backend.workflow.controller;

import com.flowforge.backend.common.exception.ApiErrors;
import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.workflow.dto.WorkflowAiFailureExplanationRequest;
import com.flowforge.backend.workflow.dto.WorkflowAiFailureExplanationResponse;
import com.flowforge.backend.workflow.service.WorkflowAiFailureExplanationService;
import com.flowforge.backend.workflow.service.AiRequestQuotaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

import static com.flowforge.backend.workflow.service.WorkflowAiGenerationService.normalizeCorrelationId;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/workflow-instances")
public class WorkflowAiFailureExplanationController {

    private final WorkflowAiFailureExplanationService explanationService;
    private final AiRequestQuotaService requestQuotaService;

    public WorkflowAiFailureExplanationController(WorkflowAiFailureExplanationService explanationService,
                                                  AiRequestQuotaService requestQuotaService) {
        this.explanationService = explanationService;
        this.requestQuotaService = requestQuotaService;
    }

    @PostMapping("/{instanceId}/ai-failure-explanation")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_RUN_READ')")
    public WorkflowAiFailureExplanationResponse explain(@PathVariable UUID tenantId,
                                                         @PathVariable UUID instanceId,
                                                         @Valid @RequestBody WorkflowAiFailureExplanationRequest request,
                                                         @AuthenticationPrincipal IdentityPrincipal principal,
                                                         @RequestHeader(value = "X-Correlation-ID", required = false)
                                                         String requestedCorrelationId,
                                                         HttpServletRequest servletRequest,
                                                         HttpServletResponse servletResponse) {
        String correlationId = normalizeCorrelationId(requestedCorrelationId);
        servletRequest.setAttribute(ApiErrors.CORRELATION_ID_ATTRIBUTE, correlationId);
        servletResponse.setHeader("X-Correlation-ID", correlationId);
        return requestQuotaService.execute(principal.getUserId(), tenantId,
                () -> explanationService.explain(principal.getUserId(), tenantId, instanceId, request, correlationId));
    }
}
