package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.dto.WorkflowAiOptimizationRequest;
import com.flowforge.backend.workflow.dto.WorkflowAiOptimizationResponse;
import com.flowforge.backend.workflow.dto.WorkflowAiOptimizationResponse.Bottleneck;
import com.flowforge.backend.workflow.dto.WorkflowAiOptimizationResponse.Hypothesis;
import com.flowforge.backend.workflow.dto.WorkflowAiOptimizationResponse.OptimizationAi;
import com.flowforge.backend.workflow.dto.WorkflowAiOptimizationResponse.Recommendation;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsFilter;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse;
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
public class WorkflowAiOptimizationService {

    private static final int MAX_CONTEXT_BYTES = 32_768;
    private static final int MAX_RESPONSE_BYTES = 16_384;
    private static final Set<String> RESPONSE_FIELDS = Set.of("summary", "bottlenecks", "hypotheses",
            "recommendations", "limitations");

    private final WorkflowAnalyticsService analyticsService;
    private final WorkflowAiServiceClient aiServiceClient;
    private final ObjectMapper objectMapper;

    public WorkflowAiOptimizationService(WorkflowAnalyticsService analyticsService,
                                         WorkflowAiServiceClient aiServiceClient, ObjectMapper objectMapper) {
        this.analyticsService = analyticsService;
        this.aiServiceClient = aiServiceClient;
        this.objectMapper = objectMapper;
    }

    public WorkflowAiOptimizationResponse optimize(UUID actorUserId, UUID tenantId, UUID workflowId,
                                                    WorkflowAiOptimizationRequest request, String correlationId) {
        WorkflowAnalyticsResponse metrics = analyticsService.getMetrics(actorUserId, tenantId, workflowId,
                new WorkflowAnalyticsFilter(request.from(), request.to(), request.versionId(), request.page(),
                        request.size()));
        Map<String, Object> context = Map.of("analytics", objectMapper.valueToTree(metrics));
        if (objectMapper.writeValueAsBytes(context).length > MAX_CONTEXT_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ANALYTICS_CONTEXT_TOO_LARGE",
                    "The selected analytics context exceeds the supported size.");
        }
        if (metrics.sampleCounts().totalExecutions() < 3) {
            return new WorkflowAiOptimizationResponse(metrics, new OptimizationAi(
                    "There are not enough executions in this cohort to identify reliable optimization patterns.",
                    List.of(), List.of(), List.of(),
                    List.of("At least three executions are required before AI-generated optimization analysis is offered.")));
        }

        String question = request.question() == null || request.question().isBlank()
                ? "Identify evidence-based workflow optimization opportunities from these metrics."
                : request.question().trim();
        String response = aiServiceClient.optimizeWorkflow(question, context, correlationId);
        return new WorkflowAiOptimizationResponse(metrics, parseResponse(response, allowedMetricIds(metrics)));
    }

    private OptimizationAi parseResponse(String response, Set<String> allowedMetricIds) {
        if (response == null || response.getBytes(StandardCharsets.UTF_8).length > MAX_RESPONSE_BYTES) {
            throw invalidResponse();
        }
        try {
            JsonNode root = objectMapper.readTree(response);
            if (root == null || !root.isObject() || root.size() != RESPONSE_FIELDS.size()
                    || RESPONSE_FIELDS.stream().anyMatch(field -> !root.has(field))) {
                throw invalidResponse();
            }
            String summary = readString(root.get("summary"), 4_000);
            List<Bottleneck> bottlenecks = readBottlenecks(root.get("bottlenecks"), allowedMetricIds);
            List<Hypothesis> hypotheses = readHypotheses(root.get("hypotheses"), allowedMetricIds);
            List<Recommendation> recommendations = readRecommendations(root.get("recommendations"), allowedMetricIds);
            List<String> limitations = readStringList(root.get("limitations"), 8, 800);
            if (summary.isBlank()) throw invalidResponse();
            return new OptimizationAi(summary, bottlenecks, hypotheses, recommendations, limitations);
        } catch (ApiException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw invalidResponse();
        }
    }

    private List<Bottleneck> readBottlenecks(JsonNode node, Set<String> allowedMetricIds) {
        if (node == null || !node.isArray() || node.size() > 8) throw invalidResponse();
        List<Bottleneck> values = new ArrayList<>();
        for (JsonNode value : node) {
            requireFields(value, Set.of("observation", "metricRefs"));
            values.add(new Bottleneck(readString(value.get("observation"), 1_000),
                    readReferences(value.get("metricRefs"), allowedMetricIds)));
        }
        return values;
    }

    private List<Hypothesis> readHypotheses(JsonNode node, Set<String> allowedMetricIds) {
        if (node == null || !node.isArray() || node.size() > 8) throw invalidResponse();
        List<Hypothesis> values = new ArrayList<>();
        for (JsonNode value : node) {
            requireFields(value, Set.of("hypothesis", "metricRefs"));
            values.add(new Hypothesis(readString(value.get("hypothesis"), 1_000),
                    readReferences(value.get("metricRefs"), allowedMetricIds)));
        }
        return values;
    }

    private List<Recommendation> readRecommendations(JsonNode node, Set<String> allowedMetricIds) {
        if (node == null || !node.isArray() || node.size() > 8) throw invalidResponse();
        List<Recommendation> values = new ArrayList<>();
        for (JsonNode value : node) {
            requireFields(value, Set.of("suggestion", "metricRefs", "limitations"));
            values.add(new Recommendation(readString(value.get("suggestion"), 1_000),
                    readReferences(value.get("metricRefs"), allowedMetricIds),
                    readStringList(value.get("limitations"), 6, 800)));
        }
        return values;
    }

    private List<String> readReferences(JsonNode node, Set<String> allowedMetricIds) {
        List<String> references = readStringList(node, 50, 180);
        Set<String> unique = new HashSet<>(references);
        if (unique.size() != references.size() || !allowedMetricIds.containsAll(unique)) throw invalidResponse();
        return references;
    }

    private List<String> readStringList(JsonNode node, int maxItems, int maxLength) {
        if (node == null || !node.isArray() || node.size() > maxItems) throw invalidResponse();
        List<String> values = new ArrayList<>();
        for (JsonNode value : node) {
            String text = readString(value, maxLength);
            if (text.isBlank()) throw invalidResponse();
            values.add(text);
        }
        return values;
    }

    private static String readString(JsonNode node, int maxLength) {
        if (node == null || !node.isString() || node.stringValue().length() > maxLength) throw invalidResponse();
        return node.stringValue();
    }

    private static void requireFields(JsonNode node, Set<String> fields) {
        if (node == null || !node.isObject() || node.size() != fields.size()
                || fields.stream().anyMatch(field -> !node.has(field))) throw invalidResponse();
    }

    private static Set<String> allowedMetricIds(WorkflowAnalyticsResponse metrics) {
        Set<String> ids = new HashSet<>();
        if (metrics.workflowDuration().averageMs() != null) ids.add(metrics.workflowDuration().averageMetricId());
        if (metrics.workflowDuration().minimumMs() != null) ids.add(metrics.workflowDuration().minimumMetricId());
        if (metrics.workflowDuration().maximumMs() != null) ids.add(metrics.workflowDuration().maximumMetricId());
        if (metrics.outcomeRates().completionRate() != null) ids.add(metrics.outcomeRates().completionMetricId());
        if (metrics.outcomeRates().failureRate() != null) ids.add(metrics.outcomeRates().failureMetricId());
        if (metrics.approvalMetrics().averageDecisionWaitMs() != null) {
            ids.add(metrics.approvalMetrics().averageDecisionWaitMetricId());
        }
        if (metrics.approvalMetrics().averagePendingAgeMs() != null) ids.add(metrics.approvalMetrics().pendingAgeMetricId());
        metrics.stepMetrics().content().forEach(step -> ids.add(step.metricId()));
        metrics.executionTrends().forEach(bucket -> ids.add(bucket.metricId()));
        return ids;
    }

    private static ApiException invalidResponse() {
        return new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_INVALID_RESPONSE",
                "The workflow optimization service returned an invalid response.");
    }
}
