package com.flowforge.backend.workflow.service;

import com.flowforge.backend.workflow.config.WorkflowAiDataProcessingProperties;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowAiDataProcessingPolicyTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void removesSensitiveFieldsAndConfiguredAdditionalFieldsRecursively() {
        WorkflowAiDataProcessingProperties properties = new WorkflowAiDataProcessingProperties();
        properties.setAdditionalExcludedFields(List.of("analytics.customLabel"));
        WorkflowAiDataProcessingPolicy policy = new WorkflowAiDataProcessingPolicy(properties, objectMapper);
        Map<String, Object> context = Map.of(
                "safeLabel", "retain this description",
                "contactEmail", "owner@example.invalid",
                "configuration", Map.of("key", "status", "value", "CONFIDENTIAL_CONFIG_SENTINEL"),
                "condition", Map.of("value", "CONFIDENTIAL_CONDITION_SENTINEL"),
                "steps", List.of(Map.of("configuration", Map.of("key", "status",
                        "value", "NESTED_CONFIG_VALUE_SENTINEL"))),
                "transitions", List.of(Map.of("condition", Map.of("value", "NESTED_CONDITION_VALUE_SENTINEL"))),
                "analytics", Map.of("customLabel", "CUSTOM_PRIVATE_SENTINEL", "sampleCount", 3,
                        "workflowId", "PRIVATE_WORKFLOW_ID_SENTINEL"));

        String filtered = objectMapper.writeValueAsString(policy.filterContext(context));

        assertTrue(filtered.contains("retain this description"));
        assertTrue(filtered.contains("sampleCount"));
        assertFalse(filtered.contains("owner@example.invalid"));
        assertFalse(filtered.contains("CONFIDENTIAL_CONFIG_SENTINEL"));
        assertFalse(filtered.contains("CONFIDENTIAL_CONDITION_SENTINEL"));
        assertFalse(filtered.contains("NESTED_CONFIG_VALUE_SENTINEL"));
        assertFalse(filtered.contains("NESTED_CONDITION_VALUE_SENTINEL"));
        assertFalse(filtered.contains("CUSTOM_PRIVATE_SENTINEL"));
        assertFalse(filtered.contains("PRIVATE_WORKFLOW_ID_SENTINEL"));
    }

    @Test
    void redactsCommonSecretsAndPersonalIdentifiersFromFreeText() {
        WorkflowAiDataProcessingPolicy policy = new WorkflowAiDataProcessingPolicy(
                new WorkflowAiDataProcessingProperties(), objectMapper);
        String sanitized = policy.sanitizeText("Contact owner@example.invalid; password=PRIVATE_PASSWORD_SENTINEL; "
                + "Bearer PRIVATE_TOKEN_SENTINEL; SSN 123-45-6789; card 4111 1111 1111 1111");

        assertFalse(sanitized.contains("owner@example.invalid"));
        assertFalse(sanitized.contains("PRIVATE_PASSWORD_SENTINEL"));
        assertFalse(sanitized.contains("PRIVATE_TOKEN_SENTINEL"));
        assertFalse(sanitized.contains("123-45-6789"));
        assertFalse(sanitized.contains("4111 1111 1111 1111"));
    }

    @Test
    void externalProcessingIsDisabledByDefault() {
        assertFalse(new WorkflowAiDataProcessingProperties().isEnabled());
    }
}
