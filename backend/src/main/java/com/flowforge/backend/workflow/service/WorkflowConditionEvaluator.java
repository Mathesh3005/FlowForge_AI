package com.flowforge.backend.workflow.service;

import com.flowforge.backend.workflow.entity.WorkflowStep;
import com.flowforge.backend.workflow.entity.WorkflowStepType;
import com.flowforge.backend.workflow.entity.WorkflowTransition;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class WorkflowConditionEvaluator {

    private final WorkflowGraphValidator graphValidator;

    public WorkflowConditionEvaluator(WorkflowGraphValidator graphValidator) {
        this.graphValidator = graphValidator;
    }

    public WorkflowTransition selectTransition(WorkflowStep source, List<WorkflowTransition> transitions,
                                               Map<String, Object> context) {
        List<WorkflowTransition> outgoing = transitions.stream()
                .filter(transition -> transition.getSourceStepId().equals(source.getId()))
                .sorted(Comparator.comparingInt(WorkflowTransition::getPriority)).toList();
        if (source.getType() != WorkflowStepType.CONDITION) {
            if (outgoing.size() != 1 || outgoing.getFirst().getConditionExpression() != null) {
                throw invalidRoute();
            }
            return outgoing.getFirst();
        }

        if (outgoing.stream().filter(transition -> transition.getConditionExpression() == null).count() > 1) {
            throw invalidRoute();
        }
        WorkflowTransition defaultTransition = null;
        for (WorkflowTransition transition : outgoing) {
            Map<String, Object> condition = transition.getConditionExpression();
            if (condition == null) {
                if (defaultTransition != null) throw invalidRoute();
                defaultTransition = transition;
            } else if (matches(condition, context)) {
                return transition;
            }
        }
        if (defaultTransition != null) return defaultTransition;
        throw new WorkflowExecutionException("NO_MATCHING_TRANSITION", "No workflow transition condition matched.");
    }

    public boolean matches(Map<String, Object> condition, Map<String, Object> context) {
        if (!graphValidator.validateCondition(condition, "condition").isEmpty()) {
            throw new WorkflowExecutionException("INVALID_CONDITION", "The workflow contains an invalid condition.");
        }
        PathValue pathValue = resolve(context, (String) condition.get("path"));
        String operator = (String) condition.get("operator");
        if ("EXISTS".equals(operator)) return pathValue.exists();
        if (!pathValue.exists() || pathValue.value() == null) return false;
        Object expected = condition.get("value");
        return switch (operator) {
            case "EQUALS" -> scalarEquals(pathValue.value(), expected);
            case "NOT_EQUALS" -> !scalarEquals(pathValue.value(), expected);
            case "GREATER_THAN" -> compareNumbers(pathValue.value(), expected, comparison -> comparison > 0);
            case "GREATER_THAN_OR_EQUAL" -> compareNumbers(pathValue.value(), expected, comparison -> comparison >= 0);
            case "LESS_THAN" -> compareNumbers(pathValue.value(), expected, comparison -> comparison < 0);
            case "LESS_THAN_OR_EQUAL" -> compareNumbers(pathValue.value(), expected, comparison -> comparison <= 0);
            case "CONTAINS" -> contains(pathValue.value(), expected);
            default -> throw new WorkflowExecutionException("INVALID_CONDITION", "The workflow contains an invalid condition.");
        };
    }

    private static PathValue resolve(Map<String, Object> context, String path) {
        Object current = context;
        for (String segment : path.split("\\.")) {
            if (!(current instanceof Map<?, ?> map) || !map.containsKey(segment)) return new PathValue(false, null);
            current = map.get(segment);
        }
        return new PathValue(true, current);
    }

    private static boolean scalarEquals(Object left, Object right) {
        if (left instanceof Number leftNumber && right instanceof Number rightNumber) {
            Optional<BigDecimal> leftDecimal = decimal(leftNumber);
            Optional<BigDecimal> rightDecimal = decimal(rightNumber);
            return leftDecimal.isPresent() && rightDecimal.isPresent()
                    && leftDecimal.get().compareTo(rightDecimal.get()) == 0;
        }
        return left instanceof String && right instanceof String || left instanceof Boolean && right instanceof Boolean
                ? left.equals(right) : false;
    }

    private static boolean compareNumbers(Object left, Object right,
                                          java.util.function.IntPredicate predicate) {
        if (!(left instanceof Number leftNumber) || !(right instanceof Number rightNumber)) return false;
        Optional<BigDecimal> leftDecimal = decimal(leftNumber);
        Optional<BigDecimal> rightDecimal = decimal(rightNumber);
        return leftDecimal.isPresent() && rightDecimal.isPresent()
                && predicate.test(leftDecimal.get().compareTo(rightDecimal.get()));
    }

    private static Optional<BigDecimal> decimal(Number number) {
        try {
            return Optional.of(new BigDecimal(number.toString()));
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
    }

    private static boolean contains(Object container, Object value) {
        if (container instanceof String string && value instanceof String substring) {
            return string.contains(substring);
        }
        if (container instanceof Collection<?> values) {
            return values.stream().anyMatch(candidate -> scalarEquals(candidate, value));
        }
        return false;
    }

    private static WorkflowExecutionException invalidRoute() {
        return new WorkflowExecutionException("INVALID_TRANSITION_CONFIGURATION",
                "The workflow has invalid outgoing transition configuration.");
    }

    private record PathValue(boolean exists, Object value) { }
}
