package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.dto.WorkflowAiFailureExplanationRequest;
import com.flowforge.backend.workflow.dto.WorkflowAiFailureExplanationResponse;
import com.flowforge.backend.workflow.dto.WorkflowExecutionEvidenceResponse;
import com.flowforge.backend.workflow.dto.WorkflowStepAttemptEvidenceResponse;
import com.flowforge.backend.workflow.dto.WorkflowStepExecutionEvidenceResponse;
import com.flowforge.backend.workflow.entity.WorkflowFailureClassification;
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
public class WorkflowAiFailureExplanationService {

    private static final int MAX_RESPONSE_BYTES = 16_384;
    private static final Set<String> RESPONSE_FIELDS = Set.of("explanation", "confirmedFacts", "possibleCauses",
            "correctiveSuggestions", "referencedEvidenceIds", "limitations");

    private final WorkflowExecutionEvidenceService evidenceService;
    private final WorkflowFailureContextBuilder contextBuilder;
    private final WorkflowAiServiceClient aiServiceClient;
    private final ObjectMapper objectMapper;

    public WorkflowAiFailureExplanationService(WorkflowExecutionEvidenceService evidenceService,
                                               WorkflowFailureContextBuilder contextBuilder,
                                               WorkflowAiServiceClient aiServiceClient,
                                               ObjectMapper objectMapper) {
        this.evidenceService = evidenceService;
        this.contextBuilder = contextBuilder;
        this.aiServiceClient = aiServiceClient;
        this.objectMapper = objectMapper;
    }

    public WorkflowAiFailureExplanationResponse explain(UUID actorUserId, UUID tenantId, UUID instanceId,
                                                         WorkflowAiFailureExplanationRequest request,
                                                         String correlationId) {
        WorkflowExecutionEvidenceService.EvidenceSnapshot snapshot = evidenceService.getFailedEvidence(actorUserId,
                tenantId, instanceId);
        Map<String, Object> context = contextBuilder.build(snapshot.instance(), snapshot.version(), snapshot.response());
        String question = WorkflowFailureClassification.safeText(request.question(), 1_000);
        String rawResponse = aiServiceClient.explainFailure(question, context, correlationId);
        ParsedExplanation parsed = parseResponse(rawResponse, allowedEvidenceIds(snapshot.response()));
        return new WorkflowAiFailureExplanationResponse(snapshot.response(), parsed.explanation(),
                parsed.confirmedFacts(), parsed.possibleCauses(), parsed.correctiveSuggestions(),
                parsed.referencedEvidenceIds(), parsed.limitations());
    }

    private ParsedExplanation parseResponse(String response, Set<String> allowedEvidenceIds) {
        if (response == null || response.getBytes(StandardCharsets.UTF_8).length > MAX_RESPONSE_BYTES) {
            throw invalidResponse();
        }
        try {
            JsonNode root = objectMapper.readTree(response);
            if (root == null || !root.isObject() || root.size() != RESPONSE_FIELDS.size()
                    || RESPONSE_FIELDS.stream().anyMatch(field -> !root.has(field))) {
                throw invalidResponse();
            }
            String explanation = readString(root.get("explanation"), 4_000);
            List<String> confirmedFacts = readStringList(root.get("confirmedFacts"), 8, 800);
            List<String> possibleCauses = readStringList(root.get("possibleCauses"), 8, 800);
            List<String> correctiveSuggestions = readStringList(root.get("correctiveSuggestions"), 8, 800);
            List<String> references = readStringList(root.get("referencedEvidenceIds"), 100, 100);
            List<String> limitations = readStringList(root.get("limitations"), 8, 800);
            Set<String> uniqueReferences = new HashSet<>(references);
            if (explanation.isBlank() || uniqueReferences.size() != references.size()
                    || !allowedEvidenceIds.containsAll(uniqueReferences)) {
                throw invalidResponse();
            }
            return new ParsedExplanation(explanation, confirmedFacts, possibleCauses, correctiveSuggestions,
                    references, limitations);
        } catch (ApiException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw invalidResponse();
        }
    }

    private static Set<String> allowedEvidenceIds(WorkflowExecutionEvidenceResponse evidence) {
        Set<String> ids = new HashSet<>();
        for (WorkflowStepExecutionEvidenceResponse step : evidence.steps()) {
            ids.add(step.evidenceId().toString());
            for (WorkflowStepAttemptEvidenceResponse attempt : step.attempts()) {
                ids.add(attempt.evidenceId().toString());
            }
        }
        return ids;
    }

    private static String readString(JsonNode node, int maxLength) {
        if (node == null || !node.isString() || node.stringValue().length() > maxLength) throw invalidResponse();
        return node.stringValue();
    }

    private static List<String> readStringList(JsonNode node, int maxItems, int maxLength) {
        if (node == null || !node.isArray() || node.size() > maxItems) throw invalidResponse();
        List<String> values = new ArrayList<>();
        for (JsonNode value : node) {
            String text = readString(value, maxLength);
            if (text.isBlank()) throw invalidResponse();
            values.add(text);
        }
        return values;
    }

    private static ApiException invalidResponse() {
        return new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_INVALID_RESPONSE",
                "The workflow failure explanation service returned an invalid response.");
    }

    private record ParsedExplanation(String explanation, List<String> confirmedFacts, List<String> possibleCauses,
                                     List<String> correctiveSuggestions, List<String> referencedEvidenceIds,
                                     List<String> limitations) { }
}
