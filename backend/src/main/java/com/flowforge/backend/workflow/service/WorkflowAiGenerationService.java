package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.rbac.repository.RoleRepository;
import com.flowforge.backend.workflow.dto.WorkflowAiGenerationRequest;
import com.flowforge.backend.workflow.dto.WorkflowVersionResponse;
import com.flowforge.backend.workflow.dto.WorkflowDefinitionUpdateRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class WorkflowAiGenerationService {

    private static final Pattern CORRELATION_ID = Pattern.compile("[A-Za-z0-9._-]{1,100}");

    private final WorkflowVersionService versionService;
    private final RoleRepository roleRepository;
    private final WorkflowAiServiceClient aiServiceClient;
    private final WorkflowAiCandidateValidator candidateValidator;

    public WorkflowAiGenerationService(WorkflowVersionService versionService, RoleRepository roleRepository,
                                      WorkflowAiServiceClient aiServiceClient,
                                      WorkflowAiCandidateValidator candidateValidator) {
        this.versionService = versionService;
        this.roleRepository = roleRepository;
        this.aiServiceClient = aiServiceClient;
        this.candidateValidator = candidateValidator;
    }

    public WorkflowVersionResponse generate(UUID actorUserId, UUID tenantId, UUID workflowId,
                                            WorkflowAiGenerationRequest request, String requestedCorrelationId) {
        versionService.checkGenerationEligibility(actorUserId, tenantId, workflowId);
        String roleCode = request.approvalRoleCode();
        if (roleCode != null && roleRepository.findByTenantIdAndCode(tenantId, roleCode).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested role was not found.");
        }

        String correlationId = normalizeCorrelationId(requestedCorrelationId);
        String generatedJson = aiServiceClient.generate(request.prompt(), roleCode, correlationId);
        WorkflowDefinitionUpdateRequest candidate = candidateValidator.parseAndValidate(generatedJson, roleCode);
        return versionService.createGeneratedDraft(actorUserId, tenantId, workflowId, candidate);
    }

    private static String normalizeCorrelationId(String correlationId) {
        return correlationId != null && CORRELATION_ID.matcher(correlationId).matches()
                ? correlationId : UUID.randomUUID().toString();
    }
}
