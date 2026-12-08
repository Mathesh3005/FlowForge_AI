package com.flowforge.backend.workflow;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.integration.AuthenticatedApiIntegrationTest;
import com.flowforge.backend.workflow.service.WorkflowAiServiceClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "flowforge.identity.registration-enabled=true")
@AutoConfigureMockMvc
class WorkflowAiAssistantIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final String WORKFLOWS = "/api/v1/tenants/{tenantId}/workflows";
    private static final String ASSISTANT_RESPONSE = """
            {"answer":"The start step leads to the review task.","keyPoints":["The task sets reviewStatus to PENDING."],"referencedStepKeys":["review"],"limitations":["Runtime results are unavailable."]}
            """;
    private static final String EMPTY_WORKFLOW_RESPONSE = """
            {"answer":"The workflow has no supplied steps to explain.","keyPoints":[],"referencedStepKeys":[],"limitations":["No workflow steps were supplied."]}
            """;
    private static final String CORRELATION_ID = "6b53d278-1ac1-4f4d-b132-0582fccd8cd9";

    @MockitoBean
    private WorkflowAiServiceClient aiServiceClient;

    @Test
    void authorizedReaderGetsContextualAnswerForTheSelectedDefinition() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        UUID versionId = versionId(owner, tenantId, workflowId);
        putDefinition(owner, tenantId, workflowId, versionId, workflowDefinition());
        String question = "What does the review step change?";
        when(aiServiceClient.askAssistant(anyString(), anyMap(), anyString())).thenReturn(ASSISTANT_RESPONSE);

        MvcResult result = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).header("X-Correlation-ID", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("question", question, "versionId", versionId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("The start step leads to the review task."))
                .andExpect(jsonPath("$.keyPoints[0]").value("The task sets reviewStatus to PENDING."))
                .andExpect(jsonPath("$.referencedStepKeys[0]").value("review"))
                .andExpect(jsonPath("$.limitations[0]").value("Runtime results are unavailable."))
                .andReturn();

        assertEquals(CORRELATION_ID, result.getResponse().getHeader("X-Correlation-ID"));
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Map<String, Object>> contextCaptor = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(aiServiceClient).askAssistant(eq(question), contextCaptor.capture(), eq(CORRELATION_ID));
        Map<String, Object> context = contextCaptor.getValue();
        assertEquals("AI assistant workflow", context.get("workflowName"));
        @SuppressWarnings("unchecked")
        Map<String, Object> review = ((List<Map<String, Object>>) context.get("steps")).stream()
                .filter(step -> "review".equals(step.get("stepKey"))).findFirst().orElseThrow();
        assertEquals("TASK", review.get("type"));
        assertFalse(context.containsKey("tenantId"));
        assertFalse(context.containsKey("createdByMembershipId"));
    }

    @Test
    void generatesAndForwardsUuidWhenCorrelationIdIsMissing() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        when(aiServiceClient.askAssistant(anyString(), anyMap(), anyString())).thenReturn(EMPTY_WORKFLOW_RESPONSE);

        MvcResult result = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("question", "Explain this workflow."))))
                .andExpect(status().isOk()).andReturn();

        String correlationId = result.getResponse().getHeader("X-Correlation-ID");
        assertEquals(correlationId, UUID.fromString(correlationId).toString());
        verify(aiServiceClient).askAssistant(eq("Explain this workflow."), anyMap(), eq(correlationId));
    }

    @Test
    void deniesUnauthenticatedAndNonMemberRequestsBeforeCallingAi() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        TestUser outsider = createUser();

        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", tenantId, workflowId)
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Explain this workflow.\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", tenantId, workflowId)
                        .session(outsider.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Explain this workflow.\"}"))
                .andExpect(status().isForbidden());

        TestUser memberWithoutRead = createUser();
        UUID membershipId = invite(owner, tenantId, memberWithoutRead);
        acceptInvitation(memberWithoutRead, tenantId, membershipId);
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", tenantId, workflowId)
                        .session(memberWithoutRead.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Explain this workflow.\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(aiServiceClient);
    }

    @Test
    void hidesCrossTenantAndMissingWorkflowsBeforeCallingAi() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        TestUser otherOwner = createUser();
        UUID otherTenantId = createTenant(otherOwner);
        String request = "{\"question\":\"Explain this workflow.\"}";

        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", otherTenantId, workflowId)
                        .session(otherOwner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", tenantId, UUID.randomUUID())
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isNotFound());

        verifyNoInteractions(aiServiceClient);
    }

    @Test
    void rejectsBlankAndOversizedQuestionsBeforeCallingAi() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);

        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"  \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("question", "q".repeat(4_001)))))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(aiServiceClient);
    }

    @Test
    void sanitizesAssistantServiceFailures() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        when(aiServiceClient.askAssistant(anyString(), anyMap(), anyString())).thenThrow(new ApiException(
                HttpStatus.BAD_GATEWAY, "AI_SERVICE_FAILURE", "The workflow assistant service failed.",
                new IllegalStateException("private provider response")));

        MvcResult result = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Explain this workflow.\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("AI_SERVICE_FAILURE"))
                .andReturn();

        assertFalse(result.getResponse().getContentAsString().contains("private provider response"));
        assertTrue(result.getResponse().getHeader("X-Correlation-ID") != null);
    }

    @Test
    void rejectsAssistantReferencesThatAreNotInTheSuppliedWorkflow() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        String invalidResponse = """
                {"answer":"The nonexistent step approves the request.","keyPoints":[],
                 "referencedStepKeys":["not-in-context"],"limitations":[]}
                """;
        when(aiServiceClient.askAssistant(anyString(), anyMap(), anyString())).thenReturn(invalidResponse);

        MvcResult result = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-assistant/messages", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Explain this workflow.\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("AI_SERVICE_INVALID_RESPONSE"))
                .andReturn();

        assertFalse(result.getResponse().getContentAsString().contains("not-in-context"));
        assertFalse(result.getResponse().getContentAsString().contains("nonexistent step"));
    }

    private UUID createWorkflow(TestUser owner, UUID tenantId) throws Exception {
        MvcResult result = mockMvc.perform(post(WORKFLOWS, tenantId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "AI assistant workflow",
                                "description", "Definition used for assistant tests", "triggerType", "MANUAL"))))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asString());
    }

    private UUID versionId(TestUser owner, UUID tenantId, UUID workflowId) throws Exception {
        JsonNode versions = objectMapper.readTree(mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions",
                                tenantId, workflowId).session(owner.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        return UUID.fromString(versions.get(0).path("id").asString());
    }

    private void putDefinition(TestUser owner, UUID tenantId, UUID workflowId, UUID versionId,
                               Map<String, Object> definition) throws Exception {
        mockMvc.perform(put(WORKFLOWS + "/{workflowId}/versions/{versionId}/definition",
                        tenantId, workflowId, versionId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(definition)))
                .andExpect(status().isOk());
    }

    private static Map<String, Object> workflowDefinition() {
        return Map.of("triggerType", "MANUAL", "inputSchema", Map.of("type", "object"),
                "definitionMetadata", Map.of(),
                "steps", List.of(step("start", "Start", "START", Map.of()),
                        step("review", "Review request", "TASK", Map.of("key", "reviewStatus", "value", "PENDING")),
                        step("end", "End", "END", Map.of())),
                "transitions", List.of(Map.of("sourceStepKey", "start", "targetStepKey", "review", "priority", 0),
                        Map.of("sourceStepKey", "review", "targetStepKey", "end", "priority", 0)));
    }

    private static Map<String, Object> step(String key, String name, String type,
                                            Map<String, Object> configuration) {
        return Map.of("stepKey", key, "name", name, "type", type, "configuration", configuration);
    }
}
