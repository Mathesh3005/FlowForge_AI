package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.workflow.dto.WorkflowCreateRequest;
import com.flowforge.backend.workflow.dto.WorkflowDetailResponse;
import com.flowforge.backend.workflow.dto.WorkflowSummaryResponse;
import com.flowforge.backend.workflow.dto.WorkflowUpdateRequest;
import com.flowforge.backend.workflow.dto.WorkflowVersionSummaryResponse;
import com.flowforge.backend.workflow.entity.WorkflowDefinition;
import com.flowforge.backend.workflow.entity.WorkflowStatus;
import com.flowforge.backend.workflow.entity.WorkflowVersion;
import com.flowforge.backend.workflow.entity.WorkflowVersionStatus;
import com.flowforge.backend.workflow.repository.WorkflowDefinitionRepository;
import com.flowforge.backend.workflow.repository.WorkflowVersionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class WorkflowDefinitionService {

    private static final Set<String> SORT_FIELDS = Set.of("name", "status", "createdAt", "updatedAt");

    private final WorkflowDefinitionRepository workflowRepository;
    private final WorkflowVersionRepository versionRepository;
    private final TenantAccessService tenantAccessService;
    private final RbacService rbacService;

    public WorkflowDefinitionService(WorkflowDefinitionRepository workflowRepository,
                                     WorkflowVersionRepository versionRepository,
                                     TenantAccessService tenantAccessService, RbacService rbacService) {
        this.workflowRepository = workflowRepository;
        this.versionRepository = versionRepository;
        this.tenantAccessService = tenantAccessService;
        this.rbacService = rbacService;
    }

    @Transactional
    public WorkflowSummaryResponse create(UUID actorUserId, UUID tenantId, WorkflowCreateRequest request) {
        TenantMembership actor = requirePermission(actorUserId, tenantId, "WORKFLOW_CREATE");
        String triggerType = normalizeTriggerType(request.triggerType());
        try {
            WorkflowDefinition definition = workflowRepository.saveAndFlush(new WorkflowDefinition(tenantId,
                    actor.getId(), request.name().trim(), normalizeOptional(request.description())));
            versionRepository.saveAndFlush(new WorkflowVersion(tenantId, definition.getId(), 1, actor.getId(),
                    triggerType, Map.of("type", "object"), Map.of()));
            return toSummary(definition, 1);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_CREATE_CONFLICT",
                    "Unable to create the workflow with these details.", exception);
        }
    }

    @Transactional
    public WorkflowSummaryResponse update(UUID actorUserId, UUID tenantId, UUID workflowId,
                                          WorkflowUpdateRequest request) {
        requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        WorkflowDefinition definition = lockDefinition(tenantId, workflowId);
        if (definition.getStatus() == WorkflowStatus.ARCHIVED) {
            throw conflict("WORKFLOW_ARCHIVED", "An archived workflow must be activated before it can be edited.");
        }
        definition.update(request.name().trim(), normalizeOptional(request.description()));
        return toSummary(workflowRepository.saveAndFlush(definition), latestVersionNumber(tenantId, workflowId));
    }

    @Transactional(readOnly = true)
    public WorkflowDetailResponse get(UUID actorUserId, UUID tenantId, UUID workflowId) {
        requirePermission(actorUserId, tenantId, "WORKFLOW_READ");
        WorkflowDefinition definition = findDefinition(tenantId, workflowId);
        List<WorkflowVersionSummaryResponse> versions = versionRepository
                .findByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(tenantId, workflowId)
                .stream().map(WorkflowDefinitionService::toVersionSummary).toList();
        return new WorkflowDetailResponse(definition.getId(), definition.getTenantId(), definition.getName(),
                definition.getDescription(), definition.getStatus(), definition.getCurrentPublishedVersionId(),
                versions.isEmpty() ? 0 : versions.getFirst().versionNumber(), versions,
                definition.getCreatedAt(), definition.getUpdatedAt());
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkflowSummaryResponse> list(UUID actorUserId, UUID tenantId, String search,
                                                       WorkflowStatus status, int page, int size,
                                                       String sortField, String direction) {
        requirePermission(actorUserId, tenantId, "WORKFLOW_READ");
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE",
                    "Page must be non-negative and size must be between 1 and 100.");
        }
        if (search != null && search.trim().length() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SEARCH", "Search text cannot exceed 100 characters.");
        }
        String sort = sortField == null || sortField.isBlank() ? "updatedAt" : sortField;
        if (!SORT_FIELDS.contains(sort)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT", "The requested sort field is not supported.");
        }
        Sort.Direction sortDirection = "desc".equalsIgnoreCase(direction) ? Sort.Direction.DESC
                : "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : null;
        if (sortDirection == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT", "Sort direction must be asc or desc.");
        }
        String normalizedSearch = normalizeOptional(search);
        return PageResponse.from(workflowRepository.search(tenantId, status,
                        normalizedSearch == null ? "" : normalizedSearch,
                        PageRequest.of(page, size, Sort.by(sortDirection, sort)))
                .map(definition -> toSummary(definition, latestVersionNumber(tenantId, definition.getId()))));
    }

    @Transactional
    public WorkflowSummaryResponse activate(UUID actorUserId, UUID tenantId, UUID workflowId) {
        requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        WorkflowDefinition definition = lockDefinition(tenantId, workflowId);
        if (definition.getStatus() == WorkflowStatus.PUBLISHED) {
            return toSummary(definition, latestVersionNumber(tenantId, workflowId));
        }
        UUID currentVersionId = definition.getCurrentPublishedVersionId();
        WorkflowVersion currentVersion = currentVersionId == null ? null : versionRepository
                .findByTenantIdAndWorkflowDefinitionIdAndId(tenantId, workflowId, currentVersionId).orElse(null);
        if (currentVersion == null || currentVersion.getStatus() != WorkflowVersionStatus.PUBLISHED) {
            throw conflict("PUBLISHED_VERSION_REQUIRED", "A workflow requires a published version before activation.");
        }
        definition.activate();
        return toSummary(workflowRepository.saveAndFlush(definition), latestVersionNumber(tenantId, workflowId));
    }

    @Transactional
    public WorkflowSummaryResponse archive(UUID actorUserId, UUID tenantId, UUID workflowId) {
        requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        WorkflowDefinition definition = lockDefinition(tenantId, workflowId);
        definition.archive();
        return toSummary(workflowRepository.saveAndFlush(definition), latestVersionNumber(tenantId, workflowId));
    }

    WorkflowDefinition lockDefinition(UUID tenantId, UUID workflowId) {
        return workflowRepository.findForUpdate(tenantId, workflowId)
                .orElseThrow(WorkflowDefinitionService::notFound);
    }

    WorkflowDefinition findDefinition(UUID tenantId, UUID workflowId) {
        return workflowRepository.findByTenantIdAndId(tenantId, workflowId)
                .orElseThrow(WorkflowDefinitionService::notFound);
    }

    private TenantMembership requirePermission(UUID actorUserId, UUID tenantId, String permission) {
        TenantMembership membership = tenantAccessService.requireActiveTenantMembership(actorUserId, tenantId);
        rbacService.requirePermission(actorUserId, tenantId, permission);
        return membership;
    }

    private int latestVersionNumber(UUID tenantId, UUID workflowId) {
        return versionRepository.findFirstByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(tenantId, workflowId)
                .map(WorkflowVersion::getVersionNumber).orElse(0);
    }

    private static WorkflowSummaryResponse toSummary(WorkflowDefinition definition, int latestVersionNumber) {
        return new WorkflowSummaryResponse(definition.getId(), definition.getTenantId(), definition.getName(),
                definition.getDescription(), definition.getStatus(), definition.getCurrentPublishedVersionId(),
                latestVersionNumber, definition.getCreatedAt(), definition.getUpdatedAt());
    }

    private static WorkflowVersionSummaryResponse toVersionSummary(WorkflowVersion version) {
        return new WorkflowVersionSummaryResponse(version.getId(), version.getVersionNumber(), version.getStatus(),
                version.getTriggerType(), version.getPublishedAt(), version.getCreatedAt());
    }

    private static String normalizeTriggerType(String triggerType) {
        String normalized = triggerType == null ? "" : triggerType.trim().toUpperCase(Locale.ROOT);
        if (!"MANUAL".equals(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_TRIGGER_TYPE",
                    "Only MANUAL workflow triggers are supported in this milestone.");
        }
        return normalized;
    }

    private static String normalizeOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested workflow was not found.");
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }
}
