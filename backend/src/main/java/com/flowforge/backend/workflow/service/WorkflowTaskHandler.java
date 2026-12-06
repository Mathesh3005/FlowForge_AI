package com.flowforge.backend.workflow.service;

import java.util.Map;

public interface WorkflowTaskHandler {

    boolean supports(Map<String, Object> configuration);

    Map<String, Object> execute(Map<String, Object> configuration, Map<String, Object> context);
}
