package com.flowforge.backend.workflow.config;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.net.URI;

@Component
public class ProductionWorkflowAiTransportValidator {

    public ProductionWorkflowAiTransportValidator(Environment environment, WorkflowAiProperties properties) {
        boolean production = environment.acceptsProfiles(Profiles.of("prod", "production"));
        String baseUrl = properties.getBaseUrl();
        if (production && !properties.isConfigured()) {
            throw new IllegalStateException("Production requires a configured AI service URL and shared secret.");
        }
        if (baseUrl.isBlank()) {
            return;
        }

        URI uri;
        try {
            uri = URI.create(baseUrl);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("AI service URL must be a valid absolute URL.");
        }
        boolean validHostAndComponents = uri.getHost() != null && uri.getUserInfo() == null
                && uri.getQuery() == null && uri.getFragment() == null
                && (uri.getPort() == -1 || uri.getPort() >= 1 && uri.getPort() <= 65535);
        boolean secureTransport = "https".equalsIgnoreCase(uri.getScheme());
        boolean localHttp = "http".equalsIgnoreCase(uri.getScheme())
                && !production
                && environment.acceptsProfiles(Profiles.of("local", "dev", "development", "test"));
        if (!validHostAndComponents || !secureTransport && !localHttp) {
            throw new IllegalStateException("AI service URL must use HTTPS outside local development.");
        }
    }
}