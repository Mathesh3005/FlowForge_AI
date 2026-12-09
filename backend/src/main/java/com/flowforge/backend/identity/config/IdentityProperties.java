package com.flowforge.backend.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@ConfigurationProperties(prefix = "flowforge.identity")
public record IdentityProperties(boolean registrationEnabled) {
}
