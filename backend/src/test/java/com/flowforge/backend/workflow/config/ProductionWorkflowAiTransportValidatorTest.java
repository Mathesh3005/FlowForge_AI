package com.flowforge.backend.workflow.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductionWorkflowAiTransportValidatorTest {

    @Test
    void allowsHttpForLocalDevelopment() {
        WorkflowAiProperties properties = properties("http://localhost:8001");
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("local");

        assertDoesNotThrow(() -> new ProductionWorkflowAiTransportValidator(environment, properties));
    }

    @Test
    void rejectsHttpDuringProductionStartup() {
        WorkflowAiProperties properties = properties("http://ai-service.internal:8001");
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class,
                () -> new ProductionWorkflowAiTransportValidator(environment, properties));
    }

    @Test
    void rejectsHttpWhenProductionIsCombinedWithLocalDevelopmentProfiles() {
        WorkflowAiProperties properties = properties("http://ai-service.internal:8001");
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod", "local", "test");

        assertThrows(IllegalStateException.class,
                () -> new ProductionWorkflowAiTransportValidator(environment, properties));
    }

    @Test
    void rejectsHttpWhenProductionIsCombinedWithDevelopmentProfile() {
        WorkflowAiProperties properties = properties("http://ai-service.internal:8001");
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("production", "dev");

        assertThrows(IllegalStateException.class,
                () -> new ProductionWorkflowAiTransportValidator(environment, properties));
    }

    @Test
    void rejectsHttpOutsideLocalDevelopment() {
        WorkflowAiProperties properties = properties("http://ai-service.internal:8001");
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("staging");

        assertThrows(IllegalStateException.class,
                () -> new ProductionWorkflowAiTransportValidator(environment, properties));
    }

    @Test
    void acceptsHttpsDuringProductionStartup() {
        WorkflowAiProperties properties = properties("https://ai-service.internal");
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("production");

        assertDoesNotThrow(() -> new ProductionWorkflowAiTransportValidator(environment, properties));
    }

    @Test
    void productionRequiresAnHttpsServiceAndAConfiguredSharedSecret() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class,
                () -> new ProductionWorkflowAiTransportValidator(environment, new WorkflowAiProperties()));
        WorkflowAiProperties missingSecretProperties = new WorkflowAiProperties();
        missingSecretProperties.setBaseUrl("https://ai-service.internal");
        assertThrows(IllegalStateException.class,
                () -> new ProductionWorkflowAiTransportValidator(environment, missingSecretProperties));
    }

    @Test
    void rejectsCredentialsAndQueryParametersInProductionUrl() {
        WorkflowAiProperties properties = properties("https://user:password@ai-service.internal?token=secret");
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class,
                () -> new ProductionWorkflowAiTransportValidator(environment, properties));
    }

    private static WorkflowAiProperties properties(String baseUrl) {
        WorkflowAiProperties properties = new WorkflowAiProperties();
        properties.setBaseUrl(baseUrl);
        properties.setSharedSecret("unit-test-ai-service-secret-with-32-bytes");
        return properties;
    }
}