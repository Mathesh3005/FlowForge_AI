package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.config.WorkflowInputLimitsProperties;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class WorkflowInputValidator {

    private static final Set<String> SCHEMA_TYPES = Set.of("string", "number", "integer", "boolean");
    private static final Set<String> SCHEMA_KEYS = Set.of("type", "properties", "required", "additionalProperties");

    private WorkflowInputValidator() {
    }

    public static void validateSchema(Map<String, Object> schema) {
        if (schema == null || !"object".equals(schema.get("type")) || !SCHEMA_KEYS.containsAll(schema.keySet())) {
            throw invalidSchema();
        }

        Map<?, ?> properties = Map.of();
        if (schema.containsKey("properties")) {
            if (!(schema.get("properties") instanceof Map<?, ?> value)) {
                throw invalidSchema();
            }
            properties = value;
            for (Map.Entry<?, ?> entry : properties.entrySet()) {
                if (!(entry.getKey() instanceof String key) || key.isBlank()
                        || !(entry.getValue() instanceof Map<?, ?> propertySchema)
                        || propertySchema.size() != 1 || !(propertySchema.get("type") instanceof String type)
                        || !SCHEMA_TYPES.contains(type)) {
                    throw invalidSchema();
                }
            }
        }

        if (schema.containsKey("required")) {
            if (!(schema.get("required") instanceof List<?> required)) {
                throw invalidSchema();
            }
            for (Object value : required) {
                if (!(value instanceof String key) || !properties.containsKey(key)) {
                    throw invalidSchema();
                }
            }
        }
        if (schema.containsKey("additionalProperties")
                && !(schema.get("additionalProperties") instanceof Boolean)) {
            throw invalidSchema();
        }
    }

    public static void validateInput(Map<String, Object> schema, Map<String, Object> input) {
        validateInput(schema, input, new WorkflowInputLimitsProperties());
    }

    public static void validateInput(Map<String, Object> schema, Map<String, Object> input,
                                     WorkflowInputLimitsProperties limits) {
        validateSchema(schema);
        if (input == null) {
            throw invalidInput("Workflow input must be a JSON object.");
        }
        validateStructure(input, 1, new int[1], limits);

        Map<?, ?> properties = schema.get("properties") instanceof Map<?, ?> value ? value : Map.of();
        if (schema.get("required") instanceof List<?> required) {
            for (Object name : required) {
                if (!input.containsKey(name) || input.get(name) == null) {
                    throw invalidInput("A required workflow input field is missing or null.");
                }
            }
        }

        boolean additionalProperties = !Boolean.FALSE.equals(schema.get("additionalProperties"));
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            Object propertySchema = properties.get(entry.getKey());
            if (propertySchema == null) {
                if (!additionalProperties) {
                    throw invalidInput("Workflow input contains an unsupported field.");
                }
                continue;
            }
            String type = (String) ((Map<?, ?>) propertySchema).get("type");
            if (!matches(type, entry.getValue())) {
                throw invalidInput("A workflow input field has an invalid type.");
            }
        }
    }

    private static void validateStructure(Object value, int depth, int[] keyCount,
                                           WorkflowInputLimitsProperties limits) {
        if (value instanceof Map<?, ?> object) {
            if (depth > limits.getMaxDepth()) {
                throw invalidInput("Workflow input exceeds the allowed structure limits.");
            }
            if (object.size() > limits.getMaxCollectionSize()) {
                throw invalidInput("Workflow input exceeds the allowed structure limits.");
            }
            keyCount[0] += object.size();
            if (keyCount[0] > limits.getMaxKeys()) {
                throw invalidInput("Workflow input exceeds the allowed structure limits.");
            }
            for (Map.Entry<?, ?> entry : object.entrySet()) {
                if (!(entry.getKey() instanceof String key) || key.length() > limits.getMaxStringLength()) {
                    throw invalidInput("Workflow input exceeds the allowed structure limits.");
                }
                validateStructure(entry.getValue(), depth + 1, keyCount, limits);
            }
        } else if (value instanceof List<?> list) {
            if (depth > limits.getMaxDepth()) {
                throw invalidInput("Workflow input exceeds the allowed structure limits.");
            }
            if (list.size() > limits.getMaxCollectionSize()) {
                throw invalidInput("Workflow input exceeds the allowed structure limits.");
            }
            for (Object item : list) {
                validateStructure(item, depth + 1, keyCount, limits);
            }
        } else if (value instanceof String text && text.length() > limits.getMaxStringLength()) {
            throw invalidInput("Workflow input exceeds the allowed structure limits.");
        }
    }

    private static boolean matches(String type, Object value) {
        if (value == null) {
            return false;
        }
        return switch (type) {
            case "string" -> value instanceof String;
            case "boolean" -> value instanceof Boolean;
            case "number" -> value instanceof Number;
            case "integer" -> value instanceof Byte || value instanceof Short || value instanceof Integer
                    || value instanceof Long || value instanceof java.math.BigInteger
                    || value instanceof java.math.BigDecimal decimal && decimal.stripTrailingZeros().scale() <= 0;
            default -> false;
        };
    }

    private static ApiException invalidSchema() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT_SCHEMA",
                "Workflow input schemas must use the supported object schema format.");
    }

    private static ApiException invalidInput(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WORKFLOW_INPUT", message);
    }
}
