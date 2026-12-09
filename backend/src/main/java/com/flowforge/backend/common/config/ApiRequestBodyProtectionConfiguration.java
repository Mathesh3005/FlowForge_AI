package com.flowforge.backend.common.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ApiRequestBodyProtectionProperties.class)
public class ApiRequestBodyProtectionConfiguration {
}
