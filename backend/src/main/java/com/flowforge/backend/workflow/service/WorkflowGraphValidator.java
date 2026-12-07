package com.flowforge.backend.workflow.service;

import com.flowforge.backend.workflow.dto.WorkflowStepDefinitionRequest;
import com.flowforge.backend.workflow.dto.WorkflowTransitionDefinitionRequest;
import com.flowforge.backend.workflow.dto.WorkflowValidationIssue;
import com.flowforge.backend.workflow.dto.WorkflowValidationResponse;
import com.flowforge.backend.workflow.entity.WorkflowStepType;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class WorkflowGraphValidator {

    private static final Pattern CONDITION_PATH = Pattern.compile(
            "[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)*");
    private static final Pattern TASK_CONTEXT_KEY = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,99}");
    private static final Set<String> CONDITION_OPERATORS = Set.of(
            "EQUALS", "NOT_EQUALS", "GREATER_THAN", "GREATER_THAN_OR_EQUAL",
            "LESS_THAN", "LESS_THAN_OR_EQUAL", "CONTAINS", "EXISTS");

    public WorkflowValidationResponse validate(List<WorkflowStepDefinitionRequest> steps,
                                               List<WorkflowTransitionDefinitionRequest> transitions) {
        List<WorkflowValidationIssue> issues = new ArrayList<>();
        Map<String, WorkflowStepDefinitionRequest> nodes = new LinkedHashMap<>();
        Map<String, List<String>> adjacency = new LinkedHashMap<>();
        Set<String> duplicateKeys = new HashSet<>();

        if (steps == null) {
            issues.add(issue("STEPS_REQUIRED", "steps", "At least one step list is required."));
            steps = List.of();
        }
        for (int i = 0; i < steps.size(); i++) {
            WorkflowStepDefinitionRequest step = steps.get(i);
            if (step == null || step.stepKey() == null || step.type() == null) {
                issues.add(issue("INVALID_STEP", "steps[" + i + "]", "A step requires a key and supported type."));
                continue;
            }
            if (nodes.putIfAbsent(step.stepKey(), step) != null) {
                duplicateKeys.add(step.stepKey());
                issues.add(issue("DUPLICATE_STEP_KEY", "steps[" + i + "].stepKey",
                        "Step keys must be unique within a version."));
            }
            adjacency.putIfAbsent(step.stepKey(), new ArrayList<>());
            validateStepConfiguration(step, i, issues);
        }

        long startCount = steps.stream().filter(Objects::nonNull)
                .filter(step -> step.type() == WorkflowStepType.START).count();
        long endCount = steps.stream().filter(Objects::nonNull)
                .filter(step -> step.type() == WorkflowStepType.END).count();
        if (startCount != 1) {
            issues.add(issue("START_COUNT", "steps", "A workflow version must contain exactly one START step."));
        }
        if (endCount < 1) {
            issues.add(issue("END_REQUIRED", "steps", "A workflow version must contain at least one END step."));
        }

        Set<Route> routes = new HashSet<>();
        Set<SourcePriority> priorities = new HashSet<>();
        Map<String, Integer> conditionalOutgoing = new HashMap<>();
        Map<String, Integer> defaultOutgoing = new HashMap<>();
        if (transitions == null) {
            issues.add(issue("TRANSITIONS_REQUIRED", "transitions", "A transition list is required."));
            transitions = List.of();
        }
        for (int i = 0; i < transitions.size(); i++) {
            WorkflowTransitionDefinitionRequest transition = transitions.get(i);
            String path = "transitions[" + i + "]";
            if (transition == null) {
                issues.add(issue("INVALID_TRANSITION", path, "A transition cannot be null."));
                continue;
            }
            WorkflowStepDefinitionRequest source = nodes.get(transition.sourceStepKey());
            WorkflowStepDefinitionRequest target = nodes.get(transition.targetStepKey());
            if (source == null || duplicateKeys.contains(transition.sourceStepKey())) {
                issues.add(issue("INVALID_TRANSITION_SOURCE", path + ".sourceStepKey",
                        "The source step must uniquely identify a step in this version."));
            }
            if (target == null || duplicateKeys.contains(transition.targetStepKey())) {
                issues.add(issue("INVALID_TRANSITION_TARGET", path + ".targetStepKey",
                        "The target step must uniquely identify a step in this version."));
            }
            if (source != null && target != null) {
                adjacency.get(source.stepKey()).add(target.stepKey());
                if (source.stepKey().equals(target.stepKey())) {
                    issues.add(issue("SELF_LOOP", path, "A transition cannot return to its own step."));
                }
                if (!routes.add(new Route(source.stepKey(), target.stepKey(), transition.condition()))) {
                    issues.add(issue("DUPLICATE_TRANSITION", path,
                            "A transition with the same source, target, and condition already exists."));
                }
                if (!priorities.add(new SourcePriority(source.stepKey(), transition.priority()))) {
                    issues.add(issue("TRANSITION_PRIORITY_CONFLICT", path + ".priority",
                            "Transition priorities must be unique for each source step."));
                }
                if (transition.condition() != null) {
                    conditionalOutgoing.merge(source.stepKey(), 1, Integer::sum);
                    if (source.type() != WorkflowStepType.CONDITION) {
                        issues.add(issue("CONDITION_SOURCE_NOT_CONDITION", path + ".condition",
                                "Only CONDITION steps may have conditional outgoing transitions."));
                    }
                } else if (source.type() == WorkflowStepType.CONDITION) {
                    defaultOutgoing.merge(source.stepKey(), 1, Integer::sum);
                }
            }
            issues.addAll(validateCondition(transition.condition(), path + ".condition"));
        }

        for (WorkflowStepDefinitionRequest step : nodes.values()) {
            List<String> outgoing = adjacency.get(step.stepKey());
            if (step.type() == WorkflowStepType.START && stepsHaveIncoming(step.stepKey(), transitions)) {
                issues.add(issue("START_HAS_INCOMING", "steps." + step.stepKey(),
                        "The START step cannot have incoming transitions."));
            }
            if (step.type() == WorkflowStepType.END && !outgoing.isEmpty()) {
                issues.add(issue("END_HAS_OUTGOING", "steps." + step.stepKey(),
                        "The END step cannot have outgoing transitions."));
            }
            if ((step.type() == WorkflowStepType.START || step.type() == WorkflowStepType.TASK)
                    && outgoing.isEmpty()) {
                issues.add(issue("NO_OUTGOING_TRANSITIONS", "steps." + step.stepKey(),
                        "Every non-END step must have an outgoing transition."));
            }
            if (step.type() != WorkflowStepType.CONDITION && step.type() != WorkflowStepType.END
                    && outgoing.size() > 1) {
                issues.add(issue("MULTIPLE_OUTGOING_TRANSITIONS", "steps." + step.stepKey(),
                        "Only CONDITION steps may have multiple outgoing transitions."));
            }
            if (step.type() == WorkflowStepType.CONDITION && conditionalOutgoing.getOrDefault(step.stepKey(), 0) == 0) {
                issues.add(issue("CONDITION_WITHOUT_ROUTE", "steps." + step.stepKey(),
                        "A CONDITION step requires at least one conditional outgoing transition."));
            }
            if (step.type() == WorkflowStepType.CONDITION && defaultOutgoing.getOrDefault(step.stepKey(), 0) == 0) {
                issues.add(issue("CONDITION_DEFAULT_REQUIRED", "steps." + step.stepKey(),
                        "A CONDITION step requires one unconditional default transition."));
            }
            if (step.type() == WorkflowStepType.CONDITION && defaultOutgoing.getOrDefault(step.stepKey(), 0) > 1) {
                issues.add(issue("MULTIPLE_DEFAULT_TRANSITIONS", "steps." + step.stepKey(),
                        "A CONDITION step may have at most one unconditional default transition."));
            }
            if (step.type() == WorkflowStepType.APPROVAL && outgoing.size() != 1) {
                issues.add(issue("APPROVAL_ROUTE_REQUIRED", "steps." + step.stepKey(),
                        "An APPROVAL step must have exactly one unconditional outgoing transition."));
            }
        }

        detectCycle(adjacency, issues);
        if (startCount == 1) {
            String startKey = nodes.values().stream().filter(step -> step.type() == WorkflowStepType.START)
                    .map(WorkflowStepDefinitionRequest::stepKey).findFirst().orElse(null);
            if (startKey != null) {
                Set<String> reachable = reachableFrom(startKey, adjacency);
                for (String stepKey : nodes.keySet()) {
                    if (!reachable.contains(stepKey)) {
                        issues.add(issue("UNREACHABLE_STEP", "steps." + stepKey,
                                "Every step must be reachable from the START step."));
                    }
                }
            }
        }
        return new WorkflowValidationResponse(issues.isEmpty(), issues);
    }

    public List<WorkflowValidationIssue> validateCondition(Map<String, Object> condition, String path) {
        if (condition == null) {
            return List.of();
        }
        List<WorkflowValidationIssue> issues = new ArrayList<>();
        Object pathValue = condition.get("path");
        Object operatorValue = condition.get("operator");
        if (!(pathValue instanceof String fieldPath) || fieldPath.length() > 200
                || !CONDITION_PATH.matcher(fieldPath).matches()) {
            issues.add(issue("INVALID_CONDITION_PATH", path + ".path",
                    "Condition paths must be dot-separated object properties."));
        }
        if (!(operatorValue instanceof String operator) || !CONDITION_OPERATORS.contains(operator)) {
            issues.add(issue("INVALID_CONDITION_OPERATOR", path + ".operator",
                    "The condition operator is not supported."));
            return issues;
        }
        Set<String> expectedKeys = "EXISTS".equals(operator)
                ? Set.of("path", "operator") : Set.of("path", "operator", "value");
        if (!condition.keySet().equals(expectedKeys)) {
            issues.add(issue("INVALID_CONDITION_SHAPE", path,
                    "Conditions must contain only the fields required by their operator."));
        }
        if (!"EXISTS".equals(operator) && !isScalar(condition.get("value"))) {
            issues.add(issue("INVALID_CONDITION_VALUE", path + ".value",
                    "Condition values must be strings, numbers, or booleans."));
        }
        return issues;
    }

    private static void validateStepConfiguration(WorkflowStepDefinitionRequest step, int index,
                                                  List<WorkflowValidationIssue> issues) {
        String path = "steps[" + index + "].configuration";
        Map<String, Object> configuration = step.configuration();
        if (configuration == null) {
            issues.add(issue("INVALID_STEP_CONFIGURATION", path, "Step configuration must be a JSON object."));
            return;
        }
        if (step.type() == WorkflowStepType.APPROVAL) {
            Object strategy = configuration.get("assigneeStrategy");
            Set<String> allowed = "ROLE".equals(strategy)
                    ? Set.of("assigneeStrategy", "roleCode", "selfApprovalAllowed")
                    : Set.of("assigneeStrategy", "selfApprovalAllowed");
            boolean assignmentValid = "REQUESTER_MANAGER".equals(strategy)
                    || ("ROLE".equals(strategy) && configuration.get("roleCode") instanceof String roleCode
                    && !roleCode.isBlank() && roleCode.length() <= 80);
            if (!allowed.containsAll(configuration.keySet()) || !assignmentValid
                    || (configuration.containsKey("selfApprovalAllowed")
                    && !(configuration.get("selfApprovalAllowed") instanceof Boolean))) {
                issues.add(issue("INVALID_STEP_CONFIGURATION", path,
                        "APPROVAL requires REQUESTER_MANAGER or ROLE with a valid roleCode, and an optional boolean selfApprovalAllowed."));
            }
            return;
        }
        if (step.type() == WorkflowStepType.TASK) {
            Object key = configuration.get("key");
            if (!configuration.keySet().equals(Set.of("key", "value")) || !(key instanceof String keyValue)
                    || !TASK_CONTEXT_KEY.matcher(keyValue).matches()
                    || !configuration.containsKey("value") || !isScalarOrNull(configuration.get("value"))) {
                issues.add(issue("INVALID_STEP_CONFIGURATION", path,
                        "TASK configuration must set one scalar context value using a valid key."));
            }
            return;
        }
        if (!configuration.isEmpty()) {
            issues.add(issue("INVALID_STEP_CONFIGURATION", path,
                    step.type() + " steps do not accept configuration fields in this milestone."));
        }
    }

    private static boolean stepsHaveIncoming(String stepKey, List<WorkflowTransitionDefinitionRequest> transitions) {
        return transitions.stream().filter(Objects::nonNull)
                .anyMatch(transition -> stepKey.equals(transition.targetStepKey()));
    }

    private static void detectCycle(Map<String, List<String>> adjacency, List<WorkflowValidationIssue> issues) {
        Map<String, Integer> state = new HashMap<>();
        for (String node : adjacency.keySet()) {
            if (state.getOrDefault(node, 0) == 0 && visit(node, adjacency, state)) {
                issues.add(issue("GRAPH_CYCLE", "transitions", "Workflow graphs must be acyclic."));
                return;
            }
        }
    }

    private static boolean visit(String node, Map<String, List<String>> adjacency, Map<String, Integer> state) {
        state.put(node, 1);
        for (String target : adjacency.getOrDefault(node, List.of())) {
            if (state.getOrDefault(target, 0) == 1) {
                return true;
            }
            if (state.getOrDefault(target, 0) == 0 && visit(target, adjacency, state)) {
                return true;
            }
        }
        state.put(node, 2);
        return false;
    }

    private static Set<String> reachableFrom(String start, Map<String, List<String>> adjacency) {
        Set<String> reachable = new HashSet<>();
        ArrayDeque<String> pending = new ArrayDeque<>();
        pending.add(start);
        while (!pending.isEmpty()) {
            String node = pending.removeFirst();
            if (reachable.add(node)) {
                pending.addAll(adjacency.getOrDefault(node, List.of()));
            }
        }
        return reachable;
    }

    private static boolean isScalar(Object value) {
        return value instanceof String || value instanceof Number || value instanceof Boolean;
    }

    private static boolean isScalarOrNull(Object value) {
        return value == null || isScalar(value);
    }

    private static WorkflowValidationIssue issue(String code, String path, String message) {
        return new WorkflowValidationIssue(code, path, message);
    }

    private record Route(String source, String target, Map<String, Object> condition) { }
    private record SourcePriority(String source, int priority) { }
}
