package com.flowforge.backend.workflow.service;

import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class SetContextValueHandler implements WorkflowTaskHandler {

    private static final Pattern KEY = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,99}");

    @Override
    public boolean supports(Map<String, Object> configuration) {
        return configuration.keySet().equals(Set.of("key", "value"));
    }

    @Override
    public Map<String, Object> execute(Map<String, Object> configuration, Map<String, Object> context) {
        Object keyValue = configuration.get("key");
        Object value = configuration.get("value");
        if (!(keyValue instanceof String key) || !KEY.matcher(key).matches()
                || !configuration.containsKey("value") || !isScalarOrNull(value)) {
            throw new WorkflowExecutionException("INVALID_TASK_CONFIGURATION",
                    "SET_CONTEXT_VALUE requires a valid key and scalar value.");
        }
        Map<String, Object> updated = new LinkedHashMap<>(context);
        updated.put(key, value);
        return Collections.unmodifiableMap(updated);
    }

    private static boolean isScalarOrNull(Object value) {
        return value == null || value instanceof String || value instanceof Number || value instanceof Boolean;
    }
}
