package com.flowforge.backend.workflow.controller;

import com.flowforge.backend.common.exception.ApiErrors;
import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.workflow.dto.WorkflowAiGenerationRequest;
import com.flowforge.backend.workflow.dto.WorkflowVersionResponse;
import com.flowforge.backend.workflow.service.WorkflowAiGenerationService;
import com.flowforge.backend.workflow.service.AiRequestQuotaService;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/workflows")
public class WorkflowAiController {

    private final WorkflowAiGenerationService generationService;
    private final AiRequestQuotaService requestQuotaService;

    public WorkflowAiController(WorkflowAiGenerationService generationService, AiRequestQuotaService requestQuotaService) {
        this.generationService = generationService;
        this.requestQuotaService = requestQuotaService;
    }

    @PostMapping("/{workflowId}/ai-drafts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_UPDATE')")
    public WorkflowVersionResponse generateDraft(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                                 @Valid @RequestBody WorkflowAiGenerationRequest request,
                                                  @AuthenticationPrincipal IdentityPrincipal principal,
                                                  @RequestHeader(value = "X-Correlation-ID", required = false)
                                                  String correlationId, HttpServletRequest servletRequest,
                                                  HttpServletResponse servletResponse) {
        String normalizedCorrelationId = WorkflowAiGenerationService.normalizeCorrelationId(correlationId);
        servletRequest.setAttribute(ApiErrors.CORRELATION_ID_ATTRIBUTE, normalizedCorrelationId);
        servletResponse.setHeader("X-Correlation-ID", normalizedCorrelationId);
        return requestQuotaService.execute(principal.getUserId(), tenantId,
                () -> generationService.generate(principal.getUserId(), tenantId, workflowId, request,
                        normalizedCorrelationId));
    }
}
