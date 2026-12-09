package com.flowforge.backend.workflow;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.config.WorkflowInputLimitsProperties;
import com.flowforge.backend.workflow.service.WorkflowInputValidator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class WorkflowInputValidatorTest {

    @Test
    void acceptsValidObjectAndPrimitiveProperties() {
        Map<String, Object> schema = Map.of("type", "object",
                "properties", Map.of("name", Map.of("type", "string"), "count", Map.of("type", "integer")),
                "required", List.of("name"), "additionalProperties", false);

        assertDoesNotThrow(() -> WorkflowInputValidator.validateInput(schema, Map.of("name", "Run", "count", 3)));
    }

    @Test
    void rejectsMissingRequiredFieldsWrongTypesAndAdditionalFields() {
        Map<String, Object> schema = Map.of("type", "object",
                "properties", Map.of("name", Map.of("type", "string")),
                "required", List.of("name"), "additionalProperties", false);

        assertEquals("INVALID_WORKFLOW_INPUT", assertThrows(ApiException.class,
                () -> WorkflowInputValidator.validateInput(schema, Map.of())).getCode());
        assertThrows(ApiException.class,
                () -> WorkflowInputValidator.validateInput(schema, Map.of("name", 42)));
        assertThrows(ApiException.class,
                () -> WorkflowInputValidator.validateInput(schema, Map.of("name", "Run", "extra", true)));
    }

    @Test
    void rejectsUnsupportedSchemaKeywordsAndTypes() {
        assertEquals("INVALID_INPUT_SCHEMA", assertThrows(ApiException.class,
                () -> WorkflowInputValidator.validateSchema(Map.of("type", "object", "patternProperties", Map.of())))
                .getCode());
        assertThrows(ApiException.class, () -> WorkflowInputValidator.validateSchema(Map.of("type", "object",
                "properties", Map.of("value", Map.of("type", "array")))));
    }

    @Test
    void enforcesNestedDepthAndCollectionSizeAtConfiguredBoundaries() {
        WorkflowInputLimitsProperties limits = limits(2, 2, 10, 10);
        Map<String, Object> schema = Map.of("type", "object");

        assertDoesNotThrow(() -> WorkflowInputValidator.validateInput(schema,
                Map.of("values", List.of("a", "b")), limits));
        assertEquals("INVALID_WORKFLOW_INPUT", assertThrows(ApiException.class,
                () -> WorkflowInputValidator.validateInput(schema,
                        Map.of("values", List.of(Map.of("nested", true))), limits)).getCode());
        assertThrows(ApiException.class, () -> WorkflowInputValidator.validateInput(schema,
                Map.of("values", List.of("a", "b", "c")), limits));
    }

    @Test
    void enforcesAggregateKeyCountAndStringLength() {
        WorkflowInputLimitsProperties limits = limits(4, 4, 3, 3);
        Map<String, Object> schema = Map.of("type", "object");

        assertDoesNotThrow(() -> WorkflowInputValidator.validateInput(schema,
                Map.of("a", "abc", "b", Map.of("c", true)), limits));
        assertThrows(ApiException.class, () -> WorkflowInputValidator.validateInput(schema,
                Map.of("a", "abc", "b", Map.of("c", true, "d", false)), limits));
        assertThrows(ApiException.class, () -> WorkflowInputValidator.validateInput(schema,
                Map.of("a", "abcd"), limits));
    }

    private static WorkflowInputLimitsProperties limits(int depth, int collectionSize, int keys, int stringLength) {
        WorkflowInputLimitsProperties limits = new WorkflowInputLimitsProperties();
        limits.setMaxDepth(depth);
        limits.setMaxCollectionSize(collectionSize);
        limits.setMaxKeys(keys);
        limits.setMaxStringLength(stringLength);
        return limits;
    }
}
