package com.flowforge.backend.workflow.controller;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.workflow.dto.WorkflowCreateRequest;
import com.flowforge.backend.workflow.dto.WorkflowDefinitionUpdateRequest;
import com.flowforge.backend.workflow.dto.WorkflowDetailResponse;
import com.flowforge.backend.workflow.dto.WorkflowSummaryResponse;
import com.flowforge.backend.workflow.dto.WorkflowTransitionRequest;
import com.flowforge.backend.workflow.dto.WorkflowTransitionResponse;
import com.flowforge.backend.workflow.dto.WorkflowUpdateRequest;
import com.flowforge.backend.workflow.dto.WorkflowValidationResponse;
import com.flowforge.backend.workflow.dto.WorkflowVersionCreateRequest;
import com.flowforge.backend.workflow.dto.WorkflowVersionResponse;
import com.flowforge.backend.workflow.dto.WorkflowVersionSummaryResponse;
import com.flowforge.backend.workflow.entity.WorkflowStatus;
import com.flowforge.backend.workflow.service.WorkflowDefinitionService;
import com.flowforge.backend.workflow.service.WorkflowTransitionService;
import com.flowforge.backend.workflow.service.WorkflowVersionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/workflows")
public class  WorkflowController {

    private final WorkflowDefinitionService definitionService;
    private final WorkflowVersionService versionService;
    private final WorkflowTransitionService transitionService;

    public WorkflowController(WorkflowDefinitionService definitionService, WorkflowVersionService versionService,
                              WorkflowTransitionService transitionService) {
        this.definitionService = definitionService;
        this.versionService = versionService;
        this.transitionService = transitionService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_CREATE')")
    public WorkflowSummaryResponse create(@PathVariable UUID tenantId, @Valid @RequestBody WorkflowCreateRequest request,
                                          @AuthenticationPrincipal IdentityPrincipal principal) {
        return definitionService.create(principal.getUserId(), tenantId, request);
    }

    @GetMapping
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_READ')")
    public PageResponse<WorkflowSummaryResponse> list(@PathVariable UUID tenantId,
                                                       @RequestParam(required = false) String search,
                                                       @RequestParam(required = false) WorkflowStatus status,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "20") int size,
                                                       @RequestParam(defaultValue = "updatedAt") String sort,
                                                       @RequestParam(defaultValue = "desc") String direction,
                                                       @AuthenticationPrincipal IdentityPrincipal principal) {
        return definitionService.list(principal.getUserId(), tenantId, search, status, page, size, sort, direction);
    }

    @GetMapping("/{workflowId}")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_READ')")
    public WorkflowDetailResponse get(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                      @AuthenticationPrincipal IdentityPrincipal principal) {
        return definitionService.get(principal.getUserId(), tenantId, workflowId);
    }

    @PutMapping("/{workflowId}")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_UPDATE')")
    public WorkflowSummaryResponse update(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                          @Valid @RequestBody WorkflowUpdateRequest request,
                                          @AuthenticationPrincipal IdentityPrincipal principal) {
        return definitionService.update(principal.getUserId(), tenantId, workflowId, request);
    }

    @PostMapping("/{workflowId}/activate")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_UPDATE')")
    public WorkflowSummaryResponse activate(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                            @AuthenticationPrincipal IdentityPrincipal principal) {
        return definitionService.activate(principal.getUserId(), tenantId, workflowId);
    }

    @PostMapping("/{workflowId}/archive")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_UPDATE')")
    public WorkflowSummaryResponse archive(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                           @AuthenticationPrincipal IdentityPrincipal principal) {
        return definitionService.archive(principal.getUserId(), tenantId, workflowId);
    }

    @PostMapping("/{workflowId}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_UPDATE')")
    public WorkflowVersionResponse createVersion(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                                 @Valid @RequestBody WorkflowVersionCreateRequest request,
                                                 @AuthenticationPrincipal IdentityPrincipal principal) {
        return versionService.create(principal.getUserId(), tenantId, workflowId, request);
    }

    @GetMapping("/{workflowId}/versions")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_READ')")
    public List<WorkflowVersionSummaryResponse> history(@PathVariable UUID tenantId,
                                                         @PathVariable UUID workflowId,
                                                         @AuthenticationPrincipal IdentityPrincipal principal) {
        return versionService.history(principal.getUserId(), tenantId, workflowId);
    }

    @GetMapping("/{workflowId}/versions/page")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_READ')")
    public PageResponse<WorkflowVersionSummaryResponse> historyPage(@PathVariable UUID tenantId,
                                                                     @PathVariable UUID workflowId,
                                                                     @RequestParam(defaultValue = "0") int page,
                                                                     @RequestParam(defaultValue = "50") int size,
                                                                     @AuthenticationPrincipal IdentityPrincipal principal) {
        return versionService.history(principal.getUserId(), tenantId, workflowId, page, size);
    }

    @GetMapping("/{workflowId}/versions/{versionId}")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_READ')")
    public WorkflowVersionResponse getVersion(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                              @PathVariable UUID versionId,
                                              @AuthenticationPrincipal IdentityPrincipal principal) {
        return versionService.get(principal.getUserId(), tenantId, workflowId, versionId);
    }

    @PutMapping("/{workflowId}/versions/{versionId}/definition")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_UPDATE')")
    public WorkflowVersionResponse updateDefinition(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                                    @PathVariable UUID versionId,
                                                    @Valid @RequestBody WorkflowDefinitionUpdateRequest request,
                                                    @AuthenticationPrincipal IdentityPrincipal principal) {
        return versionService.updateDefinition(principal.getUserId(), tenantId, workflowId, versionId, request);
    }

    @PostMapping("/{workflowId}/versions/{versionId}/validation")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_READ')")
    public WorkflowValidationResponse validate(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                               @PathVariable UUID versionId,
                                               @AuthenticationPrincipal IdentityPrincipal principal) {
        return versionService.validate(principal.getUserId(), tenantId, workflowId, versionId);
    }

    @PostMapping("/{workflowId}/versions/{versionId}/publish")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_PUBLISH')")
    public WorkflowVersionResponse publish(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                           @PathVariable UUID versionId,
                                           @AuthenticationPrincipal IdentityPrincipal principal) {
        return versionService.publish(principal.getUserId(), tenantId, workflowId, versionId);
    }

    @PostMapping("/{workflowId}/versions/{versionId}/retire")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_PUBLISH')")
    public WorkflowVersionResponse retire(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                          @PathVariable UUID versionId,
                                          @AuthenticationPrincipal IdentityPrincipal principal) {
        return versionService.retire(principal.getUserId(), tenantId, workflowId, versionId);
    }

    @PostMapping("/{workflowId}/versions/{versionId}/transitions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_UPDATE')")
    public WorkflowTransitionResponse createTransition(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                                       @PathVariable UUID versionId,
                                                       @Valid @RequestBody WorkflowTransitionRequest request,
                                                       @AuthenticationPrincipal IdentityPrincipal principal) {
        return transitionService.create(principal.getUserId(), tenantId, workflowId, versionId, request);
    }

    @PutMapping("/{workflowId}/versions/{versionId}/transitions/{transitionId}")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_UPDATE')")
    public WorkflowTransitionResponse updateTransition(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                                       @PathVariable UUID versionId, @PathVariable UUID transitionId,
                                                       @Valid @RequestBody WorkflowTransitionRequest request,
                                                       @AuthenticationPrincipal IdentityPrincipal principal) {
        return transitionService.update(principal.getUserId(), tenantId, workflowId, versionId, transitionId, request);
    }

    @DeleteMapping("/{workflowId}/versions/{versionId}/transitions/{transitionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'WORKFLOW_UPDATE')")
    public void deleteTransition(@PathVariable UUID tenantId, @PathVariable UUID workflowId,
                                 @PathVariable UUID versionId, @PathVariable UUID transitionId,
                                 @AuthenticationPrincipal IdentityPrincipal principal) {
        transitionService.delete(principal.getUserId(), tenantId, workflowId, versionId, transitionId);
    }
}
