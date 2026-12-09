package com.flowforge.backend.workflow.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({WorkflowAiProperties.class, WorkflowAiGenerationProperties.class,
        WorkflowAiDataProcessingProperties.class, WorkflowInputLimitsProperties.class})
public class WorkflowAiConfiguration {
}
