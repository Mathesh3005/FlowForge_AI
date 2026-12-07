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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
class WorkflowAiGenerationIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final String WORKFLOWS = "/api/v1/tenants/{tenantId}/workflows";

    @MockitoBean
    private WorkflowAiServiceClient aiServiceClient;

    @Test
    void persistsGeneratedDefinitionAsANewDraftWithoutChangingExistingDraft() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        UUID originalVersionId = versionId(owner, tenantId, workflowId);
        String prompt = "Set a review status and finish.";
        when(aiServiceClient.generate(eq(prompt), isNull(), anyString()))
                .thenReturn(objectMapper.writeValueAsString(validDefinition()));

        MvcResult result = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).header("X-Correlation-ID", "test-correlation-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("prompt", prompt))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.steps.length()").value(3))
                .andReturn();

        UUID generatedVersionId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .path("id").asString());
        assertNotEquals(originalVersionId, generatedVersionId);
        assertEquals(0, version(owner, tenantId, workflowId, originalVersionId).path("steps").size());
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/validation",
                        tenantId, workflowId, generatedVersionId).session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));
        verify(aiServiceClient).generate(prompt, null, "test-correlation-1");
    }

    @Test
    void invalidOutputAndProviderFailuresDoNotCreateVersions() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        String prompt = "Create an invalid graph.";
        when(aiServiceClient.generate(eq(prompt), isNull(), anyString())).thenReturn("{}");

        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("prompt", prompt))))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("AI_GENERATION_INVALID_OUTPUT"));
        assertEquals(1, versions(owner, tenantId, workflowId).size());

        when(aiServiceClient.generate(eq(prompt), isNull(), anyString())).thenThrow(new ApiException(
                HttpStatus.TOO_MANY_REQUESTS, "AI_RATE_LIMITED", "The configured AI provider is rate limited."));
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("prompt", prompt))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("AI_RATE_LIMITED"));
        assertEquals(1, versions(owner, tenantId, workflowId).size());
    }

    @Test
    void onlyAuthorizedUsersCanGenerateAndWrongTenantResourcesRemainHidden() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"Make a draft\"}"))
                .andExpect(status().isUnauthorized());

        TestUser member = createUser();
        UUID membershipId = invite(owner, tenantId, member);
        acceptInvitation(member, tenantId, membershipId);
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(member.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"Make a draft\"}"))
                .andExpect(status().isForbidden());

        TestUser otherOwner = createUser();
        UUID otherTenantId = createTenant(otherOwner);
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", otherTenantId, workflowId)
                        .session(otherOwner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"Make a draft\"}"))
                .andExpect(status().isNotFound());
        verifyNoInteractions(aiServiceClient);
    }

    @Test
    void rejectsUnknownApprovalRolesBeforeCallingAiAndKeepsPublishedVersionsImmutable() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        UUID originalVersionId = versionId(owner, tenantId, workflowId);
        String prompt = "Generate an approval flow.";

        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("prompt", prompt,
                                "approvalRoleCode", "NO_SUCH_ROLE"))))
                .andExpect(status().isNotFound());
        verifyNoInteractions(aiServiceClient);

        putDefinition(owner, tenantId, workflowId, originalVersionId, validDefinition());
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/publish",
                        tenantId, workflowId, originalVersionId).session(owner.session()).with(csrf()))
                .andExpect(status().isOk());
        when(aiServiceClient.generate(eq(prompt), isNull(), anyString()))
                .thenReturn(objectMapper.writeValueAsString(validDefinition()));

        MvcResult generated = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("prompt", prompt))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andReturn();

        UUID generatedVersionId = UUID.fromString(objectMapper.readTree(generated.getResponse().getContentAsString())
                .path("id").asString());
        assertNotEquals(originalVersionId, generatedVersionId);
        assertEquals("PUBLISHED", version(owner, tenantId, workflowId, originalVersionId).path("status").asString());
        assertEquals(3, version(owner, tenantId, workflowId, originalVersionId).path("steps").size());
    }

    private UUID createWorkflow(TestUser owner, UUID tenantId) throws Exception {
        MvcResult result = mockMvc.perform(post(WORKFLOWS, tenantId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "AI draft workflow",
                                "description", "Generated draft test", "triggerType", "MANUAL"))))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asString());
    }

    private UUID versionId(TestUser owner, UUID tenantId, UUID workflowId) throws Exception {
        return UUID.fromString(objectMapper.readTree(mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions",
                                tenantId, workflowId).session(owner.session()))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get(0).path("id").asString());
    }

    private List<JsonNode> versions(TestUser owner, UUID tenantId, UUID workflowId) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions",
                                tenantId, workflowId).session(owner.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .valueStream().toList();
    }

    private JsonNode version(TestUser owner, UUID tenantId, UUID workflowId, UUID versionId) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions/{versionId}",
                                tenantId, workflowId, versionId).session(owner.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private void putDefinition(TestUser owner, UUID tenantId, UUID workflowId, UUID versionId,
                               Map<String, Object> definition) throws Exception {
        mockMvc.perform(put(WORKFLOWS + "/{workflowId}/versions/{versionId}/definition",
                        tenantId, workflowId, versionId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(definition)))
                .andExpect(status().isOk());
    }

    private static Map<String, Object> validDefinition() {
        return Map.of("triggerType", "MANUAL", "inputSchema", Map.of("type", "object"),
                "definitionMetadata", Map.of(),
                "steps", List.of(step("start", "START", Map.of()),
                        step("task", "TASK", Map.of("key", "reviewStatus", "value", "PENDING")),
                        step("end", "END", Map.of())),
                "transitions", List.of(Map.of("sourceStepKey", "start", "targetStepKey", "task", "priority", 0),
                        Map.of("sourceStepKey", "task", "targetStepKey", "end", "priority", 0)));
    }

    private static Map<String, Object> step(String key, String type, Map<String, Object> configuration) {
        return Map.of("stepKey", key, "name", key, "type", type, "configuration", configuration);
    }
}
