package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.config.WorkflowAiProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;

@Component
public class WorkflowAiServiceClient {

    private static final String GENERATE_PATH = "/internal/v1/workflows/generate";
    private static final String ASSISTANT_PATH = "/internal/v1/workflows/assistant";
    private static final String FAILURE_EXPLANATION_PATH = "/internal/v1/workflows/failure-explanation";
    private static final String OPTIMIZATION_PATH = "/internal/v1/workflows/optimization";

    private final WorkflowAiProperties properties;
    private final WorkflowAiDataProcessingPolicy dataProcessingPolicy;
    private final RestClient restClient;

    public WorkflowAiServiceClient(WorkflowAiProperties properties,
                                   WorkflowAiDataProcessingPolicy dataProcessingPolicy) {
        this.properties = properties;
        this.dataProcessingPolicy = dataProcessingPolicy;
        if (!properties.hasValidBaseUrl()) {
            this.restClient = null;
            return;
        }
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(properties.getConnectTimeoutMs()));
        requestFactory.setReadTimeout(Duration.ofMillis(properties.getReadTimeoutMs()));
        this.restClient = RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    public String generate(String prompt, String approvalRoleCode, String correlationId) {
        dataProcessingPolicy.requireExternalProcessingEnabled();
        if (!properties.isConfigured() || restClient == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_NOT_CONFIGURED",
                    "Workflow generation is not available.");
        }

        try {
            return restClient.post()
                    .uri(GENERATE_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getSharedSecret())
                    .header("X-Correlation-ID", correlationId)
                    .body(new WorkflowAiServiceRequest(dataProcessingPolicy.sanitizeText(prompt),
                            dataProcessingPolicy.sanitizeText(approvalRoleCode)))
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status < 200 || status >= 300) {
                            throw mapStatus(status);
                        }
                        long contentLength = response.getHeaders().getContentLength();
                        if (contentLength > properties.getMaxResponseBytes()) {
                            throw responseTooLarge();
                        }
                        try {
                            byte[] body = response.getBody().readNBytes(properties.getMaxResponseBytes() + 1);
                            if (body.length > properties.getMaxResponseBytes()) {
                                throw responseTooLarge();
                            }
                            return new String(body, StandardCharsets.UTF_8);
                        } catch (IOException exception) {
                            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE",
                                    "The workflow generation service failed.", exception);
                        }
                    });
        } catch (ApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            if (isTimeout(exception)) {
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_SERVICE_TIMEOUT",
                        "The workflow generation request timed out.");
            }
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE",
                    "The workflow generation service is unavailable.");
        } catch (RestClientException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE",
                    "The workflow generation service failed.");
        }
    }

    public String askAssistant(String question, Map<String, Object> workflowContext, String correlationId) {
        dataProcessingPolicy.requireExternalProcessingEnabled();
        if (!properties.isConfigured() || restClient == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_NOT_CONFIGURED",
                    "Workflow assistance is not available.");
        }

        try {
            return restClient.post()
                    .uri(ASSISTANT_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getSharedSecret())
                    .header("X-Correlation-ID", correlationId)
                    .body(new WorkflowAiAssistantServiceRequest(dataProcessingPolicy.sanitizeText(question),
                            dataProcessingPolicy.filterContext(workflowContext)))
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status < 200 || status >= 300) {
                            throw mapAssistantStatus(status);
                        }
                        long contentLength = response.getHeaders().getContentLength();
                        if (contentLength > properties.getMaxResponseBytes()) {
                            throw responseTooLarge();
                        }
                        try {
                            byte[] body = response.getBody().readNBytes(properties.getMaxResponseBytes() + 1);
                            if (body.length > properties.getMaxResponseBytes()) {
                                throw responseTooLarge();
                            }
                            return new String(body, StandardCharsets.UTF_8);
                        } catch (IOException exception) {
                            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE",
                                    "The workflow assistant service failed.", exception);
                        }
                    });
        } catch (ApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            if (isTimeout(exception)) {
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_SERVICE_TIMEOUT",
                        "The workflow assistant request timed out.");
            }
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE",
                    "The workflow assistant service is unavailable.");
        } catch (RestClientException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE",
                    "The workflow assistant service failed.");
        }
    }

    public String explainFailure(String question, Map<String, Object> failureContext, String correlationId) {
        dataProcessingPolicy.requireExternalProcessingEnabled();
        if (!properties.isConfigured() || restClient == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_NOT_CONFIGURED",
                    "Workflow failure explanations are not available.");
        }

        try {
            return restClient.post()
                    .uri(FAILURE_EXPLANATION_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getSharedSecret())
                    .header("X-Correlation-ID", correlationId)
                    .body(new WorkflowAiFailureExplanationServiceRequest(dataProcessingPolicy.sanitizeText(question),
                            dataProcessingPolicy.filterContext(failureContext)))
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status < 200 || status >= 300) throw mapAssistantStatus(status);
                        long contentLength = response.getHeaders().getContentLength();
                        if (contentLength > properties.getMaxResponseBytes()) throw responseTooLarge();
                        try {
                            byte[] body = response.getBody().readNBytes(properties.getMaxResponseBytes() + 1);
                            if (body.length > properties.getMaxResponseBytes()) throw responseTooLarge();
                            return new String(body, StandardCharsets.UTF_8);
                        } catch (IOException exception) {
                            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE",
                                    "The workflow failure explanation service failed.", exception);
                        }
                    });
        } catch (ApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            if (isTimeout(exception)) {
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_SERVICE_TIMEOUT",
                        "The workflow failure explanation request timed out.");
            }
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE",
                    "The workflow failure explanation service is unavailable.");
        } catch (RestClientException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE",
                    "The workflow failure explanation service failed.");
        }
    }

    public String optimizeWorkflow(String question, Map<String, Object> analyticsContext, String correlationId) {
        dataProcessingPolicy.requireExternalProcessingEnabled();
        if (!properties.isConfigured() || restClient == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_NOT_CONFIGURED",
                    "Workflow optimization is not available.");
        }

        try {
            return restClient.post()
                    .uri(OPTIMIZATION_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getSharedSecret())
                    .header("X-Correlation-ID", correlationId)
                    .body(new WorkflowAiOptimizationServiceRequest(dataProcessingPolicy.sanitizeText(question),
                            dataProcessingPolicy.filterContext(analyticsContext)))
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status < 200 || status >= 300) throw mapAssistantStatus(status);
                        long contentLength = response.getHeaders().getContentLength();
                        if (contentLength > properties.getMaxResponseBytes()) throw responseTooLarge();
                        try {
                            byte[] body = response.getBody().readNBytes(properties.getMaxResponseBytes() + 1);
                            if (body.length > properties.getMaxResponseBytes()) throw responseTooLarge();
                            return new String(body, StandardCharsets.UTF_8);
                        } catch (IOException exception) {
                            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE",
                                    "The workflow optimization service failed.", exception);
                        }
                    });
        } catch (ApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            if (isTimeout(exception)) {
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_SERVICE_TIMEOUT",
                        "The workflow optimization request timed out.");
            }
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE",
                    "The workflow optimization service is unavailable.");
        } catch (RestClientException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE",
                    "The workflow optimization service failed.");
        }
    }

    private static ApiException mapStatus(int status) {
        if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
            return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_RATE_LIMITED",
                    "The configured AI provider is rate limited.");
        }
        if (status == HttpStatus.GATEWAY_TIMEOUT.value() || status == HttpStatus.REQUEST_TIMEOUT.value()) {
            return new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_SERVICE_TIMEOUT",
                    "The workflow generation request timed out.");
        }
        if (status == HttpStatus.SERVICE_UNAVAILABLE.value()
                || status == HttpStatus.UNAUTHORIZED.value() || status == HttpStatus.FORBIDDEN.value()) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE",
                    "The workflow generation service is unavailable.");
        }
        return new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE",
                "The workflow generation service failed.");
    }

    private static ApiException mapAssistantStatus(int status) {
        if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
            return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_RATE_LIMITED",
                    "The configured AI provider is rate limited.");
        }
        if (status == HttpStatus.GATEWAY_TIMEOUT.value() || status == HttpStatus.REQUEST_TIMEOUT.value()) {
            return new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_SERVICE_TIMEOUT",
                    "The workflow assistant request timed out.");
        }
        if (status == HttpStatus.SERVICE_UNAVAILABLE.value()
                || status == HttpStatus.UNAUTHORIZED.value() || status == HttpStatus.FORBIDDEN.value()) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE",
                    "The workflow assistant service is unavailable.");
        }
        return new ApiException(HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE",
                "The workflow assistant service failed.");
    }

    private static ApiException responseTooLarge() {
        return new ApiException(HttpStatus.BAD_GATEWAY, "AI_RESPONSE_TOO_LARGE",
                "The generated workflow response was too large.");
    }

    private static boolean isTimeout(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException
                    || cause instanceof TimeoutException) {
                return true;
            }
        }
        return false;
    }

    private record WorkflowAiServiceRequest(String prompt, String approvalRoleCode) {
    }

    private record WorkflowAiAssistantServiceRequest(String question, Map<String, Object> workflowContext) {
    }

    private record WorkflowAiFailureExplanationServiceRequest(String question, Map<String, Object> failureContext) {
    }

    private record WorkflowAiOptimizationServiceRequest(String question, Map<String, Object> analyticsContext) {
    }
}
