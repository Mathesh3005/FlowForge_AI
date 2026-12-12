package com.flowforge.backend.workflow.config;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Component("aiService")
public class AiServiceHealthIndicator implements HealthIndicator {

    private final WorkflowAiProperties properties;
    private final HttpClient httpClient;

    public AiServiceHealthIndicator(WorkflowAiProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    @Override
    public Health health() {
        if (properties.getBaseUrl().isBlank()) {
            return Health.up().build();
        }
        if (!properties.isConfigured()) {
            return Health.down().build();
        }

        String baseUrl = properties.getBaseUrl().replaceAll("/+$", "");
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/health/ready"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            return response.statusCode() == 200 ? Health.up().build() : Health.down().build();
        } catch (IOException | InterruptedException | IllegalArgumentException exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return Health.down().build();
        }
    }
}
