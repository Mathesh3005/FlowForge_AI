package com.flowforge.backend.workflow;

import com.flowforge.backend.integration.AuthenticatedApiIntegrationTest;
import com.flowforge.backend.workflow.entity.WorkflowVersion;
import com.flowforge.backend.workflow.repository.WorkflowVersionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "flowforge.identity.registration-enabled=true")
@AutoConfigureMockMvc
class WorkflowManagementIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final String WORKFLOWS = "/api/v1/tenants/{tenantId}/workflows";

    @Autowired
    private WorkflowVersionRepository workflowVersionRepository;

    @Test
    void workflowVersionHistoryHasBoundedLegacyAndPagedResponses() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        JsonNode detail = objectMapper.readTree(mockMvc.perform(get(WORKFLOWS + "/{workflowId}", tenantId, workflowId)
                        .session(owner.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        UUID firstVersionId = UUID.fromString(detail.path("versions").get(0).path("id").asString());
        createVersion(owner, tenantId, workflowId, firstVersionId);

        mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions/page", tenantId, workflowId)
                        .session(owner.session()).param("page", "0").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions", tenantId, workflowId)
                        .session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void largeWorkflowVersionHistoryIsBoundedAndFullyPaginated() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        UUID membershipId = currentMembershipId(owner);
        List<WorkflowVersion> additionalVersions = IntStream.rangeClosed(2, 101)
                .mapToObj(versionNumber -> new WorkflowVersion(tenantId, workflowId, versionNumber, membershipId,
                        "MANUAL", Map.of("type", "object"), Map.of()))
                .toList();
        workflowVersionRepository.saveAllAndFlush(additionalVersions);

        mockMvc.perform(get(WORKFLOWS + "/{workflowId}", tenantId, workflowId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versions.length()").value(100))
                .andExpect(jsonPath("$.versionsTruncated").value(true))
                .andExpect(jsonPath("$.latestVersionNumber").value(101));
        mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions/page", tenantId, workflowId)
                        .session(owner.session()).param("page", "2").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(101))
                .andExpect(jsonPath("$.totalPages").value(3));
    }

    @Test
    void managesWorkflowMetadataAndEnforcesTenantAuthorization() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);

        mockMvc.perform(get(WORKFLOWS + "/{workflowId}", tenantId, workflowId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Leave approval"))
                .andExpect(jsonPath("$.latestVersionNumber").value(1));
        mockMvc.perform(put(WORKFLOWS + "/{workflowId}", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Updated leave approval",
                                "description", "Updated description"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated leave approval"));
        mockMvc.perform(get(WORKFLOWS, tenantId).session(owner.session()).param("search", "Updated"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        TestUser employee = createUser();
        UUID membershipId = invite(owner, tenantId, employee);
        acceptInvitation(employee, tenantId, membershipId);
        mockMvc.perform(get(WORKFLOWS + "/{workflowId}", tenantId, workflowId)
                        .session(employee.session()))
                .andExpect(status().isForbidden());

        TestUser otherTenantOwner = createUser();
        UUID otherTenantId = createTenant(otherTenantOwner);
        mockMvc.perform(get(WORKFLOWS + "/{workflowId}", otherTenantId, workflowId)
                        .session(otherTenantOwner.session()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(WORKFLOWS + "/{workflowId}", tenantId, workflowId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/archive", tenantId, workflowId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
    }

    @Test
    void validatesPublishesClonesAndRetiresWorkflowVersions() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        UUID firstVersionId = versionId(owner, tenantId, workflowId, 0);

        putDefinition(owner, tenantId, workflowId, firstVersionId, validDefinition(), status().isOk());
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/validation",
                        tenantId, workflowId, firstVersionId).session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/publish",
                        tenantId, workflowId, firstVersionId).session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));
        putDefinition(owner, tenantId, workflowId, firstVersionId, validDefinition(), status().isConflict());

        MvcResult secondVersion = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions",
                        tenantId, workflowId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("sourceVersionId", firstVersionId))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andReturn();
        UUID secondVersionId = UUID.fromString(objectMapper.readTree(secondVersion.getResponse().getContentAsString())
                .path("id").asString());
        mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions", tenantId, workflowId)
                        .session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].versionNumber").value(2))
                .andExpect(jsonPath("$[1].versionNumber").value(1));
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/retire",
                        tenantId, workflowId, firstVersionId).session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETIRED"));
        mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions/{versionId}",
                        tenantId, workflowId, secondVersionId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void rejectsInvalidGraphConfigurationAndPublication() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        UUID versionId = versionId(owner, tenantId, workflowId, 0);
        Map<String, Object> invalidDefinition = Map.of(
                "triggerType", "MANUAL", "inputSchema", Map.of("type", "object"), "definitionMetadata", Map.of(),
                "steps", List.of(step("task", "TASK", Map.of("script", "not executable"))),
                "transitions", List.of());
        putDefinition(owner, tenantId, workflowId, versionId, invalidDefinition, status().isOk());

        MvcResult validation = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/validation",
                        tenantId, workflowId, versionId).session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andReturn();
        String validationJson = validation.getResponse().getContentAsString();
        assertTrue(validationJson.contains("START_COUNT"));
        assertTrue(validationJson.contains("END_REQUIRED"));
        assertTrue(validationJson.contains("INVALID_STEP_CONFIGURATION"));
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/publish",
                        tenantId, workflowId, versionId).session(owner.session()).with(csrf()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createsUpdatesDeletesAndValidatesTransitionsWithinTheirDraftVersion() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        UUID versionId = versionId(owner, tenantId, workflowId, 0);
        putDefinition(owner, tenantId, workflowId, versionId, validDefinition(), status().isOk());
        JsonNode version = version(owner, tenantId, workflowId, versionId);
        UUID start = stepId(version, "start");
        UUID task = stepId(version, "task");
        UUID end = stepId(version, "end");

        MvcResult created = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/transitions",
                        tenantId, workflowId, versionId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(transition(start, end,
                                Map.of("path", "request.amount", "operator", "GREATER_THAN", "value", 10), 1))))
                .andExpect(status().isCreated())
                .andReturn();
        UUID transitionId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
                .path("id").asString());
        mockMvc.perform(put(WORKFLOWS + "/{workflowId}/versions/{versionId}/transitions/{transitionId}",
                        tenantId, workflowId, versionId, transitionId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(transition(start, end, null, 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value(2));
        mockMvc.perform(delete(WORKFLOWS + "/{workflowId}/versions/{versionId}/transitions/{transitionId}",
                        tenantId, workflowId, versionId, transitionId).session(owner.session()).with(csrf()))
                .andExpect(status().isNoContent());

        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/transitions",
                        tenantId, workflowId, versionId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(transition(start, task, null, 1))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_TRANSITION"));
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/transitions",
                        tenantId, workflowId, versionId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(transition(start, end, null, 0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRANSITION_PRIORITY_CONFLICT"));
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/transitions",
                        tenantId, workflowId, versionId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(transition(start, end,
                                Map.of("path", "1invalid", "operator", "RUN"), 2))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION_CONDITION"));

        UUID secondVersionId = createVersion(owner, tenantId, workflowId, versionId);
        UUID secondEnd = stepId(version(owner, tenantId, workflowId, secondVersionId), "end");
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/transitions",
                        tenantId, workflowId, secondVersionId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(transition(start, secondEnd, null, 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION_ENDPOINT"));
    }

    @Test
    void concurrentPublicationAllowsOnlyOneRequestToPublishTheDraft() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID workflowId = createWorkflow(owner, tenantId);
        UUID versionId = versionId(owner, tenantId, workflowId, 0);
        putDefinition(owner, tenantId, workflowId, versionId, validDefinition(), status().isOk());
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> publishAtSameTime(owner, tenantId, workflowId, versionId, ready, start));
            var second = executor.submit(() -> publishAtSameTime(owner, tenantId, workflowId, versionId, ready, start));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            List<Integer> statuses = List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
            assertEquals(1, statuses.stream().filter(code -> code == 200).count());
            assertEquals(1, statuses.stream().filter(code -> code == 409).count());
        }
    }

    private int publishAtSameTime(TestUser owner, UUID tenantId, UUID workflowId, UUID versionId,
                                  CountDownLatch ready, CountDownLatch start) {
        ready.countDown();
        try {
            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting to start concurrent publication requests.");
            }
            return mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/publish",
                            tenantId, workflowId, versionId).session(owner.session()).with(csrf()))
                    .andReturn().getResponse().getStatus();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private UUID createWorkflow(TestUser owner, UUID tenantId) throws Exception {
        MvcResult result = mockMvc.perform(post(WORKFLOWS, tenantId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Leave approval",
                                "description", "Approve leave requests", "triggerType", "MANUAL"))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asString());
    }

    private UUID versionId(TestUser owner, UUID tenantId, UUID workflowId, int index) throws Exception {
        return UUID.fromString(objectMapper.readTree(mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions",
                                tenantId, workflowId).session(owner.session()))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get(index).path("id").asString());
    }

    private UUID createVersion(TestUser owner, UUID tenantId, UUID workflowId, UUID sourceVersionId) throws Exception {
        MvcResult result = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions", tenantId, workflowId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("sourceVersionId", sourceVersionId))))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asString());
    }

    private JsonNode version(TestUser owner, UUID tenantId, UUID workflowId, UUID versionId) throws Exception {
        MvcResult result = mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions/{versionId}",
                        tenantId, workflowId, versionId).session(owner.session()))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private void putDefinition(TestUser owner, UUID tenantId, UUID workflowId, UUID versionId,
                               Map<String, Object> definition, org.springframework.test.web.servlet.ResultMatcher expected)
            throws Exception {
        mockMvc.perform(put(WORKFLOWS + "/{workflowId}/versions/{versionId}/definition",
                        tenantId, workflowId, versionId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(definition)))
                .andExpect(expected);
    }

    private static UUID stepId(JsonNode version, String key) {
        for (JsonNode step : version.path("steps")) {
            if (key.equals(step.path("stepKey").asString())) {
                return UUID.fromString(step.path("id").asString());
            }
        }
        throw new AssertionError("Missing step " + key);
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

    private static Map<String, Object> transition(UUID source, UUID target,
                                                  Map<String, Object> condition, int priority) {
        Map<String, Object> request = new java.util.HashMap<>(Map.of("sourceStepId", source, "targetStepId", target,
                "priority", priority));
        request.put("condition", condition);
        return request;
    }
}
