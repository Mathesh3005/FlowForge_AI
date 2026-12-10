package com.flowforge.backend.workflow.service;

import com.flowforge.backend.audit.service.AuditEventService;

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
import com.flowforge.backend.workflow.repository.LatestWorkflowVersionProjection;
import com.flowforge.backend.workflow.repository.WorkflowVersionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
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
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class WorkflowDefinitionService {

    private static final Set<String> SORT_FIELDS = Set.of("name", "status", "createdAt", "updatedAt");
    private static final int VERSION_HISTORY_PAGE_SIZE = 100;

    private final WorkflowDefinitionRepository workflowRepository;
    private final WorkflowVersionRepository versionRepository;
    private final TenantAccessService tenantAccessService;
    private final RbacService rbacService;
    private final AuditEventService auditEventService;

    public WorkflowDefinitionService(WorkflowDefinitionRepository workflowRepository,
                                     WorkflowVersionRepository versionRepository,
                                     TenantAccessService tenantAccessService, RbacService rbacService,
                                     AuditEventService auditEventService) {
        this.workflowRepository = workflowRepository;
        this.versionRepository = versionRepository;
        this.tenantAccessService = tenantAccessService;
        this.rbacService = rbacService;
        this.auditEventService = auditEventService;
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
            auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "WORKFLOW_CREATED",
                    "WORKFLOW", definition.getId(), Map.of("status", WorkflowStatus.DRAFT.name(), "versionNumber", 1));
            return toSummary(definition, 1);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_CREATE_CONFLICT",
                    "Unable to create the workflow with these details.", exception);
        }
    }

    @Transactional
    public WorkflowSummaryResponse update(UUID actorUserId, UUID tenantId, UUID workflowId,
                                          WorkflowUpdateRequest request) {
        TenantMembership actor = requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        WorkflowDefinition definition = lockDefinition(tenantId, workflowId);
        if (definition.getStatus() == WorkflowStatus.ARCHIVED) {
            throw conflict("WORKFLOW_ARCHIVED", "An archived workflow must be activated before it can be edited.");
        }
        definition.update(request.name().trim(), normalizeOptional(request.description()));
        WorkflowDefinition updated = workflowRepository.saveAndFlush(definition);
        auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "WORKFLOW_UPDATED",
                "WORKFLOW", workflowId, Map.of("status", updated.getStatus().name()));
        return toSummary(updated, latestVersionNumber(tenantId, workflowId));
    }

    @Transactional(readOnly = true)
    public WorkflowDetailResponse get(UUID actorUserId, UUID tenantId, UUID workflowId) {
        requirePermission(actorUserId, tenantId, "WORKFLOW_READ");
        WorkflowDefinition definition = findDefinition(tenantId, workflowId);
        Page<WorkflowVersion> versionPage = versionRepository
                .findByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(tenantId, workflowId,
                        PageRequest.of(0, VERSION_HISTORY_PAGE_SIZE));
        List<WorkflowVersionSummaryResponse> versions = versionPage.getContent().stream()
                .map(WorkflowDefinitionService::toVersionSummary).toList();
        return new WorkflowDetailResponse(definition.getId(), definition.getTenantId(), definition.getName(),
                definition.getDescription(), definition.getStatus(), definition.getCurrentPublishedVersionId(),
                versions.isEmpty() ? 0 : versions.getFirst().versionNumber(), versions,
                versionPage.getTotalElements() > versionPage.getNumberOfElements(),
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
        Page<WorkflowDefinition> definitions = workflowRepository.search(tenantId, status,
                        normalizedSearch == null ? "" : normalizedSearch,
                        PageRequest.of(page, size, Sort.by(sortDirection, sort)));
        List<UUID> workflowIds = definitions.getContent().stream().map(WorkflowDefinition::getId).toList();
        Map<UUID, Integer> latestVersionNumbers = workflowIds.isEmpty() ? Map.of()
                : versionRepository.findLatestVersionNumbers(tenantId, workflowIds).stream()
                .collect(Collectors.toMap(LatestWorkflowVersionProjection::getWorkflowDefinitionId,
                        LatestWorkflowVersionProjection::getVersionNumber));
        return PageResponse.from(definitions.map(definition -> toSummary(definition,
                latestVersionNumbers.getOrDefault(definition.getId(), 0))));
    }

    @Transactional
    public WorkflowSummaryResponse activate(UUID actorUserId, UUID tenantId, UUID workflowId) {
        TenantMembership actor = requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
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
        WorkflowDefinition activated = workflowRepository.saveAndFlush(definition);
        auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "WORKFLOW_ACTIVATED",
                "WORKFLOW", workflowId, Map.of("status", activated.getStatus().name()));
        return toSummary(activated, latestVersionNumber(tenantId, workflowId));
    }

    @Transactional
    public WorkflowSummaryResponse archive(UUID actorUserId, UUID tenantId, UUID workflowId) {
        TenantMembership actor = requirePermission(actorUserId, tenantId, "WORKFLOW_UPDATE");
        WorkflowDefinition definition = lockDefinition(tenantId, workflowId);
        definition.archive();
        WorkflowDefinition archived = workflowRepository.saveAndFlush(definition);
        auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "WORKFLOW_ARCHIVED",
                "WORKFLOW", workflowId, Map.of("status", archived.getStatus().name()));
        return toSummary(archived, latestVersionNumber(tenantId, workflowId));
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
