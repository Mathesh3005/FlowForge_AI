package com.flowforge.backend.workflow.config;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class WorkflowAiRequestBodySizeLimitFilterTest {

    private static final String URI = "/api/v1/tenants/tenant/workflows/workflow/ai-drafts";
    private static final int LIMIT = 128;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void acceptsRequestsBelowAndExactlyAtLimit() throws Exception {
        WorkflowAiRequestBodySizeLimitFilter filter = filter();
        for (int bodySize : new int[]{LIMIT - 1, LIMIT}) {
            MockHttpServletRequest request = request(bodySize);
            MockHttpServletResponse response = new MockHttpServletResponse();
            AtomicInteger bytesRead = new AtomicInteger();

            filter.doFilter(request, response, (wrappedRequest, wrappedResponse) ->
                    bytesRead.set(wrappedRequest.getInputStream().readAllBytes().length));

            assertEquals(bodySize, bytesRead.get());
            assertEquals(200, response.getStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/v1/tenants/tenant/workflows/workflow/ai-drafts",
            "/api/v1/tenants/tenant/workflows/workflow/ai-assistant/messages",
            "/api/v1/tenants/tenant/workflow-instances/instance/ai-failure-explanation",
            "/api/v1/tenants/tenant/workflows/workflow/ai-optimization"
    })
    void rejectsStreamingRequestAboveLimitWithSanitized413ForEveryAiEndpoint(String path) throws Exception {
        MockHttpServletRequest request = request(path, LIMIT + 1);
        MockHttpServletResponse response = new MockHttpServletResponse();
        HttpServletRequest unknownLengthRequest = new HttpServletRequestWrapper(request) {
            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };

        filter().doFilter(unknownLengthRequest, response, (wrappedRequest, wrappedResponse) ->
                wrappedRequest.getInputStream().readAllBytes());

        assertEquals(413, response.getStatus());
        JsonNode error = objectMapper.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        assertEquals("REQUEST_TOO_LARGE", error.path("code").asString());
        assertEquals("The request body exceeds the allowed size.", error.path("detail").asString());
        assertEquals(error.path("correlationId").asString(), response.getHeader("X-Correlation-ID"));
        assertEquals(error.path("correlationId").asString(),
                java.util.UUID.fromString(error.path("correlationId").asString()).toString());
        assertFalse(response.getContentAsString().contains("RequestBodyTooLargeException"));
    }

    private WorkflowAiRequestBodySizeLimitFilter filter() {
        WorkflowAiGenerationProperties properties = new WorkflowAiGenerationProperties();
        properties.setMaxRequestBodyBytes(LIMIT);
        return new WorkflowAiRequestBodySizeLimitFilter(properties, objectMapper);
    }

    private static MockHttpServletRequest request(int bodySize) {
        return request(URI, bodySize);
    }

    private static MockHttpServletRequest request(String path, int bodySize) {
        String prefix = "{\"prompt\":\"";
        String suffix = "\"}";
        String body = prefix + "x".repeat(bodySize - prefix.length() - suffix.length()) + suffix;
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setContentType("application/json");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }
}
