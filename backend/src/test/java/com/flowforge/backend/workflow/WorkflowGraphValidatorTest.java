package com.flowforge.backend.workflow;

import com.flowforge.backend.workflow.dto.WorkflowStepDefinitionRequest;
import com.flowforge.backend.workflow.dto.WorkflowTransitionDefinitionRequest;
import com.flowforge.backend.workflow.dto.WorkflowValidationResponse;
import com.flowforge.backend.workflow.entity.WorkflowStepType;
import com.flowforge.backend.workflow.service.WorkflowGraphValidator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowGraphValidatorTest {

    private final WorkflowGraphValidator validator = new WorkflowGraphValidator();

    @Test
    void acceptsReachableAcyclicGraphWithConditionRoutes() {
        WorkflowValidationResponse result = validator.validate(
                List.of(step("start", WorkflowStepType.START, Map.of()),
                        step("condition", WorkflowStepType.CONDITION, Map.of()),
                        step("approved", WorkflowStepType.END, Map.of()),
                        step("rejected", WorkflowStepType.END, Map.of()),
                        step("fallback", WorkflowStepType.END, Map.of())),
                List.of(transition("start", "condition", null, 0),
                        transition("condition", "approved", condition("EQUALS", true), 0),
                        transition("condition", "rejected", condition("EQUALS", false), 1),
                        transition("condition", "fallback", null, 2)));

        assertTrue(result.valid(), () -> result.issues().toString());
    }

    @Test
    void requiresExactlyOneStartAndAnEndAndReportsUnreachableSteps() {
        WorkflowValidationResponse result = validator.validate(
                List.of(step("start", WorkflowStepType.START, Map.of()),
                        step("end", WorkflowStepType.END, Map.of()),
                        step("orphan", WorkflowStepType.TASK, Map.of())),
                List.of(transition("start", "end", null, 0)));

        assertHasIssues(result, "UNREACHABLE_STEP");
        assertHasIssues(validator.validate(List.of(step("start", WorkflowStepType.START, Map.of()),
                        step("second-start", WorkflowStepType.START, Map.of()),
                        step("end", WorkflowStepType.END, Map.of())),
                List.of(transition("start", "end", null, 0))), "START_COUNT");
        assertHasIssues(validator.validate(List.of(step("only-start", WorkflowStepType.START, Map.of())), List.of()),
                "END_REQUIRED");
    }

    @Test
    void rejectsCyclesAndInvalidTransitionReferences() {
        WorkflowValidationResponse result = validator.validate(
                List.of(step("start", WorkflowStepType.START, Map.of()),
                        step("task", WorkflowStepType.TASK, Map.of()),
                        step("end", WorkflowStepType.END, Map.of())),
                List.of(transition("start", "task", null, 0),
                        transition("task", "start", null, 0),
                        transition("task", "end", null, 1),
                        transition("missing", "end", null, 2)));

        assertHasIssues(result, "GRAPH_CYCLE", "START_HAS_INCOMING", "INVALID_TRANSITION_SOURCE");
    }

    @Test
    void rejectsInvalidStepConfigurationsConditionsDuplicatesAndPriorities() {
        WorkflowValidationResponse result = validator.validate(
                List.of(step("start", WorkflowStepType.START, Map.of("script", "not executable")),
                        step("approval", WorkflowStepType.APPROVAL,
                                Map.of("assigneeStrategy", "UNKNOWN", "selfApprovalAllowed", "yes")),
                        step("end", WorkflowStepType.END, Map.of())),
                List.of(transition("start", "approval", null, 0),
                        transition("approval", "end", Map.of("path", "1invalid", "operator", "RUN",
                                "value", "x"), 0),
                        transition("approval", "end", Map.of("path", "1invalid", "operator", "RUN",
                                "value", "x"), 1),
                        transition("approval", "start", null, 0)));

        assertHasIssues(result, "INVALID_STEP_CONFIGURATION", "INVALID_CONDITION_PATH",
                "INVALID_CONDITION_OPERATOR", "DUPLICATE_TRANSITION", "TRANSITION_PRIORITY_CONFLICT");
    }

    @Test
    void allowsOneConditionDefaultAndRejectsMultipleDefaultsOrTaskBranches() {
        WorkflowValidationResponse valid = validator.validate(
                List.of(step("start", WorkflowStepType.START, Map.of()),
                        step("condition", WorkflowStepType.CONDITION, Map.of()),
                        step("matched", WorkflowStepType.END, Map.of()),
                        step("fallback", WorkflowStepType.END, Map.of())),
                List.of(transition("start", "condition", null, 0),
                        transition("condition", "matched", condition("EQUALS", true), 0),
                        transition("condition", "fallback", null, 1)));
        assertTrue(valid.valid(), () -> valid.issues().toString());

        WorkflowValidationResponse invalid = validator.validate(
                List.of(step("start", WorkflowStepType.START, Map.of()),
                        step("task", WorkflowStepType.TASK, Map.of("key", "flag", "value", true)),
                        step("end", WorkflowStepType.END, Map.of()),
                        step("fallback", WorkflowStepType.END, Map.of())),
                List.of(transition("start", "task", null, 0), transition("task", "end", null, 0),
                        transition("task", "fallback", null, 1)));
        assertHasIssues(invalid, "MULTIPLE_OUTGOING_TRANSITIONS");
    }

    @Test
    void requiresNonEndRoutesAndAConditionDefaultRoute() {
        WorkflowValidationResponse missingTaskRoute = validator.validate(
                List.of(step("start", WorkflowStepType.START, Map.of()),
                        step("task", WorkflowStepType.TASK, Map.of("key", "flag", "value", true)),
                        step("end", WorkflowStepType.END, Map.of())),
                List.of(transition("start", "task", null, 0)));
        assertHasIssues(missingTaskRoute, "NO_OUTGOING_TRANSITIONS");

        WorkflowValidationResponse missingConditionDefault = validator.validate(
                List.of(step("start", WorkflowStepType.START, Map.of()),
                        step("condition", WorkflowStepType.CONDITION, Map.of()),
                        step("end", WorkflowStepType.END, Map.of())),
                List.of(transition("start", "condition", null, 0),
                        transition("condition", "end", condition("EQUALS", true), 0)));
        assertHasIssues(missingConditionDefault, "CONDITION_DEFAULT_REQUIRED");
    }

    private static void assertHasIssues(WorkflowValidationResponse result, String... codes) {
        Set<String> actual = result.issues().stream().map(issue -> issue.code()).collect(java.util.stream.Collectors.toSet());
        for (String code : codes) {
            assertTrue(actual.contains(code), () -> "Expected issue " + code + " in " + actual);
        }
    }

    private static WorkflowStepDefinitionRequest step(String key, WorkflowStepType type,
                                                      Map<String, Object> configuration) {
        return new WorkflowStepDefinitionRequest(key, key, type, configuration, null, null);
    }

    private static WorkflowTransitionDefinitionRequest transition(String source, String target,
                                                                  Map<String, Object> condition, int priority) {
        return new WorkflowTransitionDefinitionRequest(source, target, condition, priority);
    }

    private static Map<String, Object> condition(String operator, Object value) {
        return Map.of("path", "request.approved", "operator", operator, "value", value);
    }
}
