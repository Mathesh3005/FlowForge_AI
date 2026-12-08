package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.dto.WorkflowDetailResponse;
import com.flowforge.backend.workflow.dto.WorkflowStepResponse;
import com.flowforge.backend.workflow.dto.WorkflowTransitionResponse;
import com.flowforge.backend.workflow.dto.WorkflowVersionResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class WorkflowAiAssistantContextBuilder {

    static final int MAX_CONTEXT_BYTES = 32_768;
    private static final int MAX_STEPS = 100;
    private static final int MAX_TRANSITIONS = 200;

    private final ObjectMapper objectMapper;

    public WorkflowAiAssistantContextBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> build(WorkflowDetailResponse workflow, WorkflowVersionResponse version) {
        List<Map<String, Object>> steps = new ArrayList<>();
        Set<String> stepKeys = new HashSet<>();
        for (WorkflowStepResponse step : version.steps()) {
            if (steps.size() >= MAX_STEPS) {
                break;
            }
            String stepKey = cleanText(step.stepKey(), 100);
            if (stepKey.isBlank() || !stepKeys.add(stepKey)) {
                continue;
            }
            Map<String, Object> safeStep = new LinkedHashMap<>();
            safeStep.put("stepKey", stepKey);
            safeStep.put("name", cleanText(step.name(), 160));
            safeStep.put("type", step.type().name());
            safeStep.put("configuration", sanitizeConfiguration(step.type().name(), step.configuration()));
            steps.add(safeStep);
        }

        List<Map<String, Object>> transitions = new ArrayList<>();
        for (WorkflowTransitionResponse transition : version.transitions()) {
            if (transitions.size() >= MAX_TRANSITIONS) {
                break;
            }
            String sourceStepKey = cleanText(transition.sourceStepKey(), 100);
            String targetStepKey = cleanText(transition.targetStepKey(), 100);
            if (!stepKeys.contains(sourceStepKey) || !stepKeys.contains(targetStepKey)) {
                continue;
            }
            Map<String, Object> safeTransition = new LinkedHashMap<>();
            safeTransition.put("sourceStepKey", sourceStepKey);
            safeTransition.put("targetStepKey", targetStepKey);
            safeTransition.put("condition", sanitizeCondition(transition.condition()));
            safeTransition.put("priority", transition.priority());
            transitions.add(safeTransition);
        }

        List<String> limitations = new ArrayList<>();
        limitations.add("Runtime execution history and completed approvals are not available.");
        if (version.steps().size() > MAX_STEPS || version.transitions().size() > MAX_TRANSITIONS) {
            limitations.add("The workflow definition was shortened to fit the assistant context limit.");
        }

        Map<String, Object> context = new LinkedHashMap<>();
        context.put("workflowName", cleanText(workflow.name(), 200));
        if (workflow.description() != null) {
            context.put("workflowDescription", cleanText(workflow.description(), 1_000));
        }
        context.put("versionNumber", version.versionNumber());
        context.put("versionStatus", version.status().name());
        context.put("triggerType", cleanText(version.triggerType(), 40));
        context.put("inputSchema", sanitizeInputSchema(version.inputSchema()));
        context.put("steps", steps);
        context.put("transitions", transitions);
        context.put("limitations", limitations);

        boolean shortened = false;
        while (encodedSize(context) > MAX_CONTEXT_BYTES) {
            if (!transitions.isEmpty()) {
                transitions.removeLast();
            } else if (!steps.isEmpty()) {
                String removedKey = (String) steps.removeLast().get("stepKey");
                stepKeys.remove(removedKey);
                transitions.removeIf(transition -> removedKey.equals(transition.get("sourceStepKey"))
                        || removedKey.equals(transition.get("targetStepKey")));
            } else {
                throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "AI_CONTEXT_TOO_LARGE",
                        "The workflow definition is too large to explain safely.");
            }
            if (!shortened) {
                limitations.add("Some steps or transitions were omitted to stay within the context limit.");
                shortened = true;
            }
        }
        return Map.copyOf(context);
    }

    private static Map<String, Object> sanitizeConfiguration(String type, Map<String, Object> configuration) {
        Map<String, Object> safe = new LinkedHashMap<>();
        if (configuration == null) {
            return safe;
        }
        if ("TASK".equals(type)) {
            putString(safe, "key", configuration.get("key"), 100);
            putScalar(safe, "value", configuration.get("value"), 256);
        } else if ("APPROVAL".equals(type)) {
            putString(safe, "assigneeStrategy", configuration.get("assigneeStrategy"), 40);
            putString(safe, "roleCode", configuration.get("roleCode"), 100);
            putBoolean(safe, "selfApprovalAllowed", configuration.get("selfApprovalAllowed"));
        }
        return safe;
    }

    private static Map<String, Object> sanitizeInputSchema(Map<String, Object> schema) {
        Map<String, Object> safe = new LinkedHashMap<>();
        if (schema == null) {
            return safe;
        }
        putString(safe, "type", schema.get("type"), 40);
        Object rawProperties = schema.get("properties");
        if (rawProperties instanceof Map<?, ?> properties) {
            Map<String, Object> safeProperties = new LinkedHashMap<>();
            properties.entrySet().stream().limit(50).forEach(entry -> {
                if (entry.getKey() instanceof String key && entry.getValue() instanceof Map<?, ?> property) {
                    Object type = property.get("type");
                    if (type instanceof String typeName) {
                        safeProperties.put(cleanText(key, 100), Map.of("type", cleanText(typeName, 40)));
                    }
                }
            });
            safe.put("properties", safeProperties);
        }
        Object rawRequired = schema.get("required");
        if (rawRequired instanceof List<?> required) {
            safe.put("required", required.stream().filter(String.class::isInstance).map(String.class::cast)
                    .limit(50).map(value -> cleanText(value, 100)).toList());
        }
        putBoolean(safe, "additionalProperties", schema.get("additionalProperties"));
        return safe;
    }

    private static Map<String, Object> sanitizeCondition(Map<String, Object> condition) {
        if (condition == null) {
            return null;
        }
        Map<String, Object> safe = new LinkedHashMap<>();
        putString(safe, "path", condition.get("path"), 200);
        putString(safe, "operator", condition.get("operator"), 40);
        putScalar(safe, "value", condition.get("value"), 256);
        return safe;
    }

    private static void putString(Map<String, Object> target, String key, Object value, int maxLength) {
        if (value instanceof String text) {
            target.put(key, cleanText(text, maxLength));
        }
    }

    private static void putBoolean(Map<String, Object> target, String key, Object value) {
        if (value instanceof Boolean) {
            target.put(key, value);
        }
    }

    private static void putScalar(Map<String, Object> target, String key, Object value, int maxLength) {
        if (value instanceof String text) {
            target.put(key, cleanText(text, maxLength));
        } else if (value instanceof Number || value instanceof Boolean) {
            target.put(key, value);
        }
    }

    private static String cleanText(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String sanitized = value.replaceAll("\\p{Cntrl}", "").strip();
        return sanitized.length() > maxLength ? sanitized.substring(0, maxLength) : sanitized;
    }

    private int encodedSize(Map<String, Object> context) {
        return objectMapper.writeValueAsString(context).getBytes(StandardCharsets.UTF_8).length;
    }
}
