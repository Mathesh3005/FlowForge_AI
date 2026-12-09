package com.flowforge.backend.common;

import com.flowforge.backend.integration.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "flowforge.api.request-body.max-bytes=128",
        "flowforge.api.request-body.max-json-depth=4"
})
@AutoConfigureMockMvc
class ApiRequestBodyProtectionIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void acceptsRequestAtConfiguredByteLimit() throws Exception {
        String body = padToLimit("{\"email\":\"a@example.com\"}", 128);

        mockMvc.perform(post("/api/v1/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void rejectsRequestAboveConfiguredByteLimitWithSanitized413() throws Exception {
        String body = padToLimit("{\"email\":\"a@example.com\"}", 129);

        mockMvc.perform(post("/api/v1/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("REQUEST_TOO_LARGE"))
                .andExpect(jsonPath("$.detail").value("The request body exceeds the allowed size."));
    }

    @Test
    void rejectsExcessivelyNestedJsonBeforeRequestBinding() throws Exception {
        String body = "{\"email\":[[[[[0]]]]],\"password\":\"ignored\"}";

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUEST_BODY_TOO_DEEP"))
                .andExpect(jsonPath("$.detail").value("The JSON request body exceeds the allowed nesting depth."));
    }

    private static String padToLimit(String body, int byteLimit) {
        return body + " ".repeat(byteLimit - body.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
    }
}
