package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.dto.WorkflowAiAssistantRequest;
import com.flowforge.backend.workflow.dto.WorkflowAiAssistantResponse;
import com.flowforge.backend.workflow.dto.WorkflowDetailResponse;
import com.flowforge.backend.workflow.dto.WorkflowVersionResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class WorkflowAiAssistantService {

    private static final int MAX_RESPONSE_BYTES = 16_384;
    private static final Set<String> RESPONSE_FIELDS = Set.of("answer", "keyPoints", "referencedStepKeys",
            "limitations");

    private final WorkflowDefinitionService definitionService;
    private final WorkflowVersionService versionService;
    private final WorkflowAiAssistantContextBuilder contextBuilder;
    private final WorkflowAiServiceClient aiServiceClient;
    private final ObjectMapper objectMapper;

    public WorkflowAiAssistantService(WorkflowDefinitionService definitionService,
                                     WorkflowVersionService versionService,
                                     WorkflowAiAssistantContextBuilder contextBuilder,
                                     WorkflowAiServiceClient aiServiceClient,
                                     ObjectMapper objectMapper) {
        this.definitionService = definitionService;
        this.versionService = versionService;
        this.contextBuilder = contextBuilder;
        this.aiServiceClient = aiServiceClient;
        this.objectMapper = objectMapper;
    }

    public WorkflowAiAssistantResponse answer(UUID actorUserId, UUID tenantId, UUID workflowId,
                                               WorkflowAiAssistantRequest request, String correlationId) {
        WorkflowDetailResponse workflow = definitionService.get(actorUserId, tenantId, workflowId);
        UUID versionId = request.versionId() == null ? selectDefaultVersion(workflow) : request.versionId();
        WorkflowVersionResponse version = versionService.get(actorUserId, tenantId, workflowId, versionId);
        Map<String, Object> context = contextBuilder.build(workflow, version);
        String response = aiServiceClient.askAssistant(request.question(), context, correlationId);
        return parseResponse(response, allowedStepKeys(context));
    }

    private static UUID selectDefaultVersion(WorkflowDetailResponse workflow) {
        if (workflow.currentPublishedVersionId() != null) {
            return workflow.currentPublishedVersionId();
        }
        return workflow.versions().stream().findFirst().map(version -> version.id())
                .orElseThrow(WorkflowAiAssistantService::notFound);
    }

    private WorkflowAiAssistantResponse parseResponse(String response, Set<String> allowedStepKeys) {
        if (response == null || response.getBytes(StandardCharsets.UTF_8).length > MAX_RESPONSE_BYTES) {
            throw invalidResponse();
        }
        try {
            JsonNode root = objectMapper.readTree(response);
            if (root == null || !root.isObject() || root.size() != RESPONSE_FIELDS.size()
                    || RESPONSE_FIELDS.stream().anyMatch(field -> !root.has(field))) {
                throw invalidResponse();
            }
            String answer = readString(root.get("answer"), 4_000);
            List<String> keyPoints = readStringList(root.get("keyPoints"), 8, 1_000);
            List<String> referencedStepKeys = readStringList(root.get("referencedStepKeys"), 100, 100);
            List<String> limitations = readStringList(root.get("limitations"), 8, 1_000);
            Set<String> uniqueReferences = new HashSet<>(referencedStepKeys);
            if (answer.isBlank() || uniqueReferences.size() != referencedStepKeys.size()
                    || !allowedStepKeys.containsAll(uniqueReferences)) {
                throw invalidResponse();
            }
            return new WorkflowAiAssistantResponse(answer, keyPoints, referencedStepKeys, limitations);
        } catch (ApiException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw invalidResponse();
        }
    }

    private static String readString(JsonNode node, int maxLength) {
        if (node == null || !node.isString()) {
            throw invalidResponse();
        }
        String value = node.stringValue();
        if (value.length() > maxLength) {
            throw invalidResponse();
        }
        return value;
    }

    private static List<String> readStringList(JsonNode node, int maxItems, int maxLength) {
        if (node == null || !node.isArray() || node.size() > maxItems) {
            throw invalidResponse();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode value : node) {
            String text = readString(value, maxLength);
            if (text.isBlank()) {
                throw invalidResponse();
            }
            values.add(text);
        }
        return values;
    }

    private static Set<String> allowedStepKeys(Map<String, Object> context) {
        Set<String> stepKeys = new HashSet<>();
        Object rawSteps = context.get("steps");
        if (rawSteps instanceof List<?> steps) {
            for (Object rawStep : steps) {
                if (rawStep instanceof Map<?, ?> step && step.get("stepKey") instanceof String key) {
                    stepKeys.add(key);
                }
            }
        }
        return stepKeys;
    }

    private static ApiException invalidResponse() {
        return new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_INVALID_RESPONSE",
                "The workflow assistant returned an invalid response.");
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested workflow was not found.");
    }
}
