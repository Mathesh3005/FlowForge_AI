package com.flowforge.backend.workflow.service;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class WorkflowTaskHandlerRegistry {

    private final List<WorkflowTaskHandler> handlers;

    public WorkflowTaskHandlerRegistry(List<WorkflowTaskHandler> handlers) {
        this.handlers = List.copyOf(handlers);
    }

    public Map<String, Object> execute(Map<String, Object> configuration, Map<String, Object> context) {
        List<WorkflowTaskHandler> matches = handlers.stream().filter(handler -> handler.supports(configuration)).toList();
        if (matches.size() != 1) {
            throw new WorkflowExecutionException(matches.isEmpty() ? "UNSUPPORTED_TASK_HANDLER" : "AMBIGUOUS_TASK_HANDLER",
                    matches.isEmpty() ? "No registered workflow task handler supports this configuration."
                            : "More than one registered workflow task handler supports this configuration.");
        }
        return matches.getFirst().execute(configuration, context);
    }
}
