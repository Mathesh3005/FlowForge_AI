package com.flowforge.backend.workflow;

import com.flowforge.backend.workflow.service.SetContextValueHandler;
import com.flowforge.backend.workflow.service.WorkflowConditionEvaluator;
import com.flowforge.backend.workflow.service.WorkflowExecutionException;
import com.flowforge.backend.workflow.service.WorkflowGraphValidator;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowConditionEvaluatorTest {

    private final WorkflowConditionEvaluator evaluator = new WorkflowConditionEvaluator(new WorkflowGraphValidator());
    private final SetContextValueHandler handler = new SetContextValueHandler();

    @Test
    void evaluatesSupportedScalarOperators() {
        Map<String, Object> context = Map.of("status", "READY", "count", 4, "enabled", true,
                "items", List.of("a", "b"), "nested", Map.of("value", 10));

        assertTrue(matches("status", "EQUALS", "READY", context));
        assertTrue(matches("status", "NOT_EQUALS", "DONE", context));
        assertTrue(matches("count", "GREATER_THAN", 3, context));
        assertTrue(matches("count", "GREATER_THAN_OR_EQUAL", 4, context));
        assertTrue(matches("count", "LESS_THAN", 5, context));
        assertTrue(matches("count", "LESS_THAN_OR_EQUAL", 4, context));
        assertTrue(matches("status", "CONTAINS", "EAD", context));
        assertTrue(matches("items", "CONTAINS", "b", context));
        assertTrue(evaluator.matches(Map.of("path", "nested.value", "operator", "EXISTS"), context));
        assertTrue(evaluator.matches(Map.of("path", "enabled", "operator", "EQUALS", "value", true), context));
    }

    @Test
    void handlesMissingValuesAndTypeMismatchesPredictably() {
        Map<String, Object> context = Map.of("count", 4, "status", "READY");

        assertFalse(evaluator.matches(Map.of("path", "missing", "operator", "EXISTS"), context));
        assertFalse(matches("missing", "EQUALS", "READY", context));
        assertFalse(matches("count", "CONTAINS", "4", context));
        assertFalse(matches("status", "GREATER_THAN", 2, context));
        assertFalse(matches("invalidNumber", "GREATER_THAN", 0, Map.of("invalidNumber", Double.NaN)));
    }

    @Test
    void rejectsExecutableOrMalformedConditionShapes() {
        Map<String, Object> malicious = Map.of("path", "status", "operator", "EQUALS", "value", "READY",
                "expression", "T(java.lang.Runtime).getRuntime()");

        WorkflowExecutionException exception = assertThrows(WorkflowExecutionException.class,
                () -> evaluator.matches(malicious, Map.of("status", "READY")));
        assertEquals("INVALID_CONDITION", exception.getCode());
    }

    @Test
    void setContextValueValidatesAndCopiesContext() {
        Map<String, Object> original = Map.of("existing", true);
        Map<String, Object> updated = handler.execute(Map.of("key", "approvalStatus", "value", "PENDING"), original);

        assertEquals(Map.of("existing", true, "approvalStatus", "PENDING"), updated);
        assertEquals(Map.of("existing", true), original);
        assertThrows(WorkflowExecutionException.class,
                () -> handler.execute(Map.of("key", "bad.key", "value", "PENDING"), original));
        assertThrows(WorkflowExecutionException.class,
                () -> handler.execute(Map.of("key", "status", "value", Map.of("script", "unsafe")), original));
    }

    @Test
    void permitsNullContextValuesButRequiresTheValueField() {
        Map<String, Object> configuration = new HashMap<>();
        configuration.put("key", "optionalValue");
        configuration.put("value", null);
        assertTrue(handler.execute(configuration, Map.of()).containsKey("optionalValue"));
        assertThrows(WorkflowExecutionException.class,
                () -> handler.execute(Map.of("key", "missingValue"), Map.of()));
    }

    private boolean matches(String path, String operator, Object value, Map<String, Object> context) {
        return evaluator.matches(Map.of("path", path, "operator", operator, "value", value), context);
    }
}
