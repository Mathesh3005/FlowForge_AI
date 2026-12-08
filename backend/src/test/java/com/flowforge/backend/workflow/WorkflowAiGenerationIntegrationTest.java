package com.flowforge.backend.workflow;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.integration.AuthenticatedApiIntegrationTest;
import com.flowforge.backend.workflow.service.WorkflowAiServiceClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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

@SpringBootTest(properties = {
        "flowforge.identity.registration-enabled=true",
        "flowforge.workflow.ai-generation.max-request-body-bytes=128"
})
@AutoConfigureMockMvc
class WorkflowAiGenerationIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final String WORKFLOWS = "/api/v1/tenants/{tenantId}/workflows";
    private static final String CORRELATION_ID = "6b53d278-1ac1-4f4d-b132-0582fccd8cd9";

    @MockitoBean
    private WorkflowAiServiceClient aiServiceClient;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
                        .session(owner.session()).with(csrf()).header("X-Correlation-ID", CORRELATION_ID)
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
        assertEquals(CORRELATION_ID, result.getResponse().getHeader("X-Correlation-ID"));
        assertEquals(0, version(owner, tenantId, workflowId, originalVersionId).path("steps").size());
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/validation",
                        tenantId, workflowId, generatedVersionId).session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));
        verify(aiServiceClient).generate(prompt, null, CORRELATION_ID);
    }

    @Test
    void generatesUuidCorrelationIdWhenMissingAndForwardsTheSameValue() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        String prompt = "Generate a draft with an internally generated trace ID.";
        java.util.concurrent.atomic.AtomicReference<String> forwardedId = new java.util.concurrent.atomic.AtomicReference<>();
        when(aiServiceClient.generate(eq(prompt), isNull(), anyString())).thenAnswer(invocation -> {
            forwardedId.set(invocation.getArgument(2));
            return objectMapper.writeValueAsString(validDefinition());
        });

        MvcResult result = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("prompt", prompt))))
                .andExpect(status().isCreated())
                .andReturn();

        String responseId = result.getResponse().getHeader("X-Correlation-ID");
        assertEquals(responseId, UUID.fromString(responseId).toString());
        assertEquals(responseId, forwardedId.get());
    }

    @Test
    void rejectsInvalidCorrelationIdsBeforeCallingAiService() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);

        MvcResult result = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).header("X-Correlation-ID", "not-a-uuid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("prompt", "safe synthetic prompt"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CORRELATION_ID"))
                .andReturn();

        String responseId = result.getResponse().getHeader("X-Correlation-ID");
        assertEquals(responseId, UUID.fromString(responseId).toString());
        assertEquals(responseId, objectMapper.readTree(result.getResponse().getContentAsString())
                .path("correlationId").asString());
        verifyNoInteractions(aiServiceClient);
    }

    @Test
    void enforcesRawRequestBodyLimitBelowAtAndAboveConfiguredSize() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        when(aiServiceClient.generate(anyString(), isNull(), anyString()))
                .thenReturn(objectMapper.writeValueAsString(validDefinition()));

        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(generationRequestOfSize(127)))
                .andExpect(status().isCreated());
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(generationRequestOfSize(128)))
                .andExpect(status().isCreated());

        MvcResult oversized = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(generationRequestOfSize(129)))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("REQUEST_TOO_LARGE"))
                .andReturn();

        String errorBody = oversized.getResponse().getContentAsString();
        assertEquals("The request body exceeds the allowed size.",
                objectMapper.readTree(errorBody).path("detail").asString());
        org.junit.jupiter.api.Assertions.assertFalse(errorBody.contains("WorkflowAiRequestBodySizeLimitFilter"));
        org.junit.jupiter.api.Assertions.assertFalse(errorBody.contains("java.io.IOException"));
        verify(aiServiceClient, org.mockito.Mockito.times(2)).generate(anyString(), isNull(), anyString());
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
    void rollsBackVersionAndPersistedStepsWhenTransitionPersistenceFails() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        String prompt = "Create a workflow that will fail during transition persistence.";
        when(aiServiceClient.generate(eq(prompt), isNull(), anyString()))
                .thenReturn(objectMapper.writeValueAsString(validDefinition()));

        long versionsBefore = countForWorkflow("workflow_versions", workflowId);
        long stepsBefore = countForWorkflow("workflow_steps", workflowId);
        long transitionsBefore = countForWorkflow("workflow_transitions", workflowId);
        jdbcTemplate.execute("DROP TRIGGER IF EXISTS fail_generated_transition_insert ON workflow_transitions");
        jdbcTemplate.execute("DROP FUNCTION IF EXISTS fail_generated_transition_insert()");
        jdbcTemplate.execute("""
                CREATE FUNCTION fail_generated_transition_insert() RETURNS trigger AS $$
                BEGIN
                    RAISE EXCEPTION 'injected generated-draft persistence failure' USING ERRCODE = '23514';
                END;
                $$ LANGUAGE plpgsql
                """);
        jdbcTemplate.execute("""
                CREATE TRIGGER fail_generated_transition_insert
                BEFORE INSERT ON workflow_transitions
                FOR EACH ROW EXECUTE FUNCTION fail_generated_transition_insert()
                """);

        try {
            mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                            .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("prompt", prompt))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("WORKFLOW_DEFINITION_CONFLICT"));
        } finally {
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS fail_generated_transition_insert ON workflow_transitions");
            jdbcTemplate.execute("DROP FUNCTION IF EXISTS fail_generated_transition_insert()");
        }

        assertEquals(versionsBefore, countForWorkflow("workflow_versions", workflowId));
        assertEquals(stepsBefore, countForWorkflow("workflow_steps", workflowId));
        assertEquals(transitionsBefore, countForWorkflow("workflow_transitions", workflowId));
        assertEquals(1, versions(owner, tenantId, workflowId).size());
    }

    @Test
    void concurrentGenerationAllocatesDistinctCompleteVersionsForOneWorkflow() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        String prompt = "Generate two coordinated drafts.";
        String generatedDefinition = objectMapper.writeValueAsString(validDefinition());
        CountDownLatch aiCallsStarted = new CountDownLatch(2);
        CountDownLatch releaseAiCalls = new CountDownLatch(1);
        when(aiServiceClient.generate(eq(prompt), isNull(), anyString())).thenAnswer(invocation -> {
            aiCallsStarted.countDown();
            if (!aiCallsStarted.await(10, TimeUnit.SECONDS)
                    || !releaseAiCalls.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent generation test timed out.");
            }
            return generatedDefinition;
        });

        ExecutorService executor = Executors.newFixedThreadPool(2);
        MvcResult first;
        MvcResult second;
        try {
            Future<MvcResult> firstRequest = executor.submit(() -> performGeneration(owner, tenantId, workflowId,
                    prompt));
            Future<MvcResult> secondRequest = executor.submit(() -> performGeneration(owner, tenantId, workflowId,
                    prompt));
            assertTrue(aiCallsStarted.await(10, TimeUnit.SECONDS), "Both AI calls should reach the barrier.");
            releaseAiCalls.countDown();
            first = firstRequest.get(20, TimeUnit.SECONDS);
            second = secondRequest.get(20, TimeUnit.SECONDS);
        } finally {
            releaseAiCalls.countDown();
            executor.shutdownNow();
        }

        assertEquals(201, first.getResponse().getStatus());
        assertEquals(201, second.getResponse().getStatus());
        JsonNode firstDraft = objectMapper.readTree(first.getResponse().getContentAsString());
        JsonNode secondDraft = objectMapper.readTree(second.getResponse().getContentAsString());
        assertEquals(List.of(2, 3), List.of(firstDraft.path("versionNumber").asInt(),
                secondDraft.path("versionNumber").asInt()).stream().sorted().toList());
        assertEquals(3, firstDraft.path("steps").size());
        assertEquals(2, firstDraft.path("transitions").size());
        assertEquals(3, secondDraft.path("steps").size());
        assertEquals(2, secondDraft.path("transitions").size());

        List<JsonNode> persistedVersions = versions(owner, tenantId, workflowId);
        List<Integer> versionNumbers = persistedVersions.stream().map(version -> version.path("versionNumber").asInt())
                .toList();
        assertEquals(3, versionNumbers.size());
        assertEquals(List.of(1, 2, 3), versionNumbers.stream().sorted().toList());
        assertEquals(versionNumbers.size(), versionNumbers.stream().collect(Collectors.toSet()).size());
        assertEquals(6, countForWorkflow("workflow_steps", workflowId));
        assertEquals(4, countForWorkflow("workflow_transitions", workflowId));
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

    private long countForWorkflow(String table, UUID workflowId) {
        String query = switch (table) {
            case "workflow_versions" -> "SELECT COUNT(*) FROM workflow_versions WHERE workflow_definition_id = ?";
            case "workflow_steps" -> "SELECT COUNT(*) FROM workflow_steps s JOIN workflow_versions v "
                    + "ON v.id = s.workflow_version_id WHERE v.workflow_definition_id = ?";
            case "workflow_transitions" -> "SELECT COUNT(*) FROM workflow_transitions t JOIN workflow_versions v "
                    + "ON v.id = t.workflow_version_id WHERE v.workflow_definition_id = ?";
            default -> throw new IllegalArgumentException("Unsupported workflow persistence table.");
        };
        return jdbcTemplate.queryForObject(query, Long.class, workflowId);
    }

    private MvcResult performGeneration(TestUser owner, UUID tenantId, UUID workflowId, String prompt)
            throws Exception {
        return mockMvc.perform(post(WORKFLOWS + "/{workflowId}/ai-drafts", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("prompt", prompt))))
                .andReturn();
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

    private static String generationRequestOfSize(int size) {
        String prefix = "{\"prompt\":\"";
        String suffix = "\"}";
        return prefix + "x".repeat(size - prefix.length() - suffix.length()) + suffix;
    }

    private static Map<String, Object> step(String key, String type, Map<String, Object> configuration) {
        return Map.of("stepKey", key, "name", key, "type", type, "configuration", configuration);
    }
}
