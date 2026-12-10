package com.flowforge.backend.workflow.service;

import com.flowforge.backend.workflow.dto.WorkflowDetailResponse;
import com.flowforge.backend.workflow.dto.WorkflowStepResponse;
import com.flowforge.backend.workflow.dto.WorkflowTransitionResponse;
import com.flowforge.backend.workflow.dto.WorkflowVersionResponse;
import com.flowforge.backend.workflow.entity.WorkflowStatus;
import com.flowforge.backend.workflow.entity.WorkflowStepType;
import com.flowforge.backend.workflow.entity.WorkflowVersionStatus;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowAiAssistantContextBuilderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final WorkflowAiAssistantContextBuilder builder = new WorkflowAiAssistantContextBuilder(objectMapper);

    @Test
    void includesOnlySanitizedAndRelevantDefinitionFields() {
        WorkflowDetailResponse workflow = workflow("Sensitive\u0007 workflow", "Safe description");
        WorkflowVersionResponse version = version(
                List.of(step("review", "Review request", WorkflowStepType.TASK,
                        Map.of("key", "status", "value", "PENDING", "private", "discard me"))),
                List.of());

        Map<String, Object> context = builder.build(workflow, version);
        @SuppressWarnings("unchecked")
        Map<String, Object> step = (Map<String, Object>) ((List<?>) context.get("steps")).getFirst();
        @SuppressWarnings("unchecked")
        Map<String, Object> configuration = (Map<String, Object>) step.get("configuration");

        assertEquals("Sensitive workflow", context.get("workflowName"));
        assertEquals("review", step.get("stepKey"));
        assertEquals(Map.of("key", "status", "value", "PENDING"), configuration);
        assertFalse(context.containsKey("tenantId"));
        assertTrue(((List<?>) context.get("limitations")).stream()
                .anyMatch(value -> value.toString().contains("Runtime execution history")));
    }

    @Test
    void boundsLargeDefinitionsAndReportsTruncation() {
        List<WorkflowStepResponse> steps = new ArrayList<>();
        List<WorkflowTransitionResponse> transitions = new ArrayList<>();
        for (int index = 0; index < 100; index++) {
            steps.add(step("step-" + index, "n".repeat(150), WorkflowStepType.TASK,
                    Map.of("key", "k".repeat(100), "value", "v".repeat(256))));
            if (index > 0) {
                transitions.add(transition("step-" + (index - 1), "step-" + index));
            }
        }

        Map<String, Object> context = builder.build(workflow("Large workflow", null), version(steps, transitions));
        int encodedSize = objectMapper.writeValueAsString(context).getBytes(StandardCharsets.UTF_8).length;

        assertTrue(encodedSize <= WorkflowAiAssistantContextBuilder.MAX_CONTEXT_BYTES);
        assertTrue(((List<?>) context.get("steps")).size() < steps.size());
        assertTrue(((List<?>) context.get("limitations")).stream()
                .anyMatch(value -> value.toString().contains("omitted")));
    }

    private static WorkflowDetailResponse workflow(String name, String description) {
        return new WorkflowDetailResponse(UUID.randomUUID(), UUID.randomUUID(), name, description,
                WorkflowStatus.DRAFT, null, 1, List.of(), false, Instant.now(), Instant.now());
    }

    private static WorkflowVersionResponse version(List<WorkflowStepResponse> steps,
                                                   List<WorkflowTransitionResponse> transitions) {
        return new WorkflowVersionResponse(UUID.randomUUID(), UUID.randomUUID(), 1, WorkflowVersionStatus.DRAFT,
                "MANUAL", Map.of("type", "object"), Map.of(), UUID.randomUUID(), null, null,
                Instant.now(), steps, transitions);
    }

    private static WorkflowStepResponse step(String key, String name, WorkflowStepType type,
                                             Map<String, Object> configuration) {
        return new WorkflowStepResponse(UUID.randomUUID(), key, name, type, configuration,
                BigDecimal.ZERO, BigDecimal.ZERO, Instant.now());
    }

    private static WorkflowTransitionResponse transition(String source, String target) {
        return new WorkflowTransitionResponse(UUID.randomUUID(), UUID.randomUUID(), source, UUID.randomUUID(), target,
                null, 0, Instant.now());
    }
}
