package com.flowforge.backend.workflow.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "flowforge.workflow.dispatcher", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class WorkflowExecutionSchedulingConfiguration {
}
