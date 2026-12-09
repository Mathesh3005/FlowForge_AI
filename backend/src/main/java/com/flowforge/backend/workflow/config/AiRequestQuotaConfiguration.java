package com.flowforge.backend.workflow.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AiRequestQuotaProperties.class)
public class AiRequestQuotaConfiguration {
}
