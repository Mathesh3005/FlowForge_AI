package com.flowforge.backend.workflow;

import com.flowforge.backend.integration.AuthenticatedApiIntegrationTest;
import com.flowforge.backend.workflow.repository.ApprovalDecisionRepository;
import com.flowforge.backend.workflow.repository.StepAttemptRepository;
import com.flowforge.backend.workflow.repository.StepExecutionRepository;
import com.flowforge.backend.workflow.repository.WorkflowInstanceRepository;
import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;
import com.flowforge.backend.workflow.service.WorkflowExecutionClaimService;
import com.flowforge.backend.workflow.service.WorkflowExecutionDispatcher;
import com.flowforge.backend.workflow.service.WorkflowExecutionFinalizer;
import com.flowforge.backend.workflow.service.WorkflowExecutionRecoveryService;
import com.flowforge.backend.workflow.service.WorkflowExecutionClaim;
import com.flowforge.backend.workflow.service.StepProcessingResult;
import com.flowforge.backend.workflow.service.WorkflowAiServiceClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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

@SpringBootTest(properties = {"flowforge.identity.registration-enabled=true",
        "flowforge.workflow.dispatcher.fixed-delay-ms=3600000"})
@AutoConfigureMockMvc
class WorkflowInstanceIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final String WORKFLOWS = "/api/v1/tenants/{tenantId}/workflows";
    private static final String INSTANCES = "/api/v1/tenants/{tenantId}/workflow-instances";

    @Autowired
    private WorkflowExecutionDispatcher executionDispatcher;

    @Autowired
    private WorkflowExecutionClaimService executionClaimService;

    @Autowired
    private StepExecutionRepository stepExecutionRepository;

    @Autowired
    private StepAttemptRepository stepAttemptRepository;

    @Autowired
    private WorkflowInstanceRepository workflowInstanceRepository;

    @Autowired
    private ApprovalDecisionRepository approvalDecisionRepository;

    @Autowired
    private WorkflowExecutionFinalizer executionFinalizer;

    @Autowired
    private WorkflowExecutionRecoveryService executionRecoveryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private WorkflowAiServiceClient aiServiceClient;

    @Test
    void executionPayloadRequiresExplicitPermissionForAllDetailResponses() throws Exception {
        drainPendingWork();
        TestUser tenantAdministrator = createUser();
        UUID tenantId = createTenant(tenantAdministrator);
        PublishedWorkflow workflow = createPublishedWorkflow(tenantAdministrator, tenantId);
        String inputSecret = "input-sensitive-value-" + UUID.randomUUID();
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(tenantAdministrator.session()).with(csrf())
                        .header("Idempotency-Key", "payload-access-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(),
                                Map.of("name", inputSecret)))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.inputData.name").value(inputSecret))
                .andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());
        assertEquals(1, countPayloadAccessEvents(tenantId, instanceId));
        String contextSecret = "context-sensitive-value-" + UUID.randomUUID();
        String outputSecret = "output-sensitive-value-" + UUID.randomUUID();
        jdbcTemplate.update("UPDATE workflow_instances SET context_data = ?::jsonb, output_data = ?::jsonb WHERE id = ?",
                objectMapper.writeValueAsString(Map.of("secret", contextSecret)),
                objectMapper.writeValueAsString(Map.of("secret", outputSecret)), instanceId);

        assertPayloadVisible(tenantAdministrator, tenantId, instanceId, inputSecret, contextSecret, outputSecret);
        assertEquals(2, countPayloadAccessEvents(tenantId, instanceId));
        String auditMetadata = jdbcTemplate.queryForObject("SELECT metadata::text FROM audit_logs " +
                "WHERE tenant_id = ? AND action = 'WORKFLOW_EXECUTION_PAYLOAD_ACCESSED' " +
                "AND resource_id = ? ORDER BY occurred_at DESC LIMIT 1", String.class, tenantId, instanceId);
        assertFalse(auditMetadata.contains(inputSecret));
        assertFalse(auditMetadata.contains(contextSecret));
        assertFalse(auditMetadata.contains(outputSecret));

        TestUser workflowAdministrator = createUser();
        grantBuiltInRole(tenantAdministrator, workflowAdministrator, tenantId, "WORKFLOW_ADMIN");
        TestUser manager = createUser();
        grantBuiltInRole(tenantAdministrator, manager, tenantId, "MANAGER");
        TestUser auditor = createUser();
        grantBuiltInRole(tenantAdministrator, auditor, tenantId, "AUDITOR");

        assertPayloadHidden(workflowAdministrator, tenantId, instanceId);
        assertPayloadHidden(manager, tenantId, instanceId);
        assertPayloadHidden(auditor, tenantId, instanceId);
        assertEquals(2, countPayloadAccessEvents(tenantId, instanceId));

        MvcResult cancelled = mockMvc.perform(post(INSTANCES + "/{instanceId}/cancel", tenantId, instanceId)
                        .session(workflowAdministrator.session()).with(csrf()))
                .andExpect(status().isOk()).andReturn();
        assertPayloadFieldsAbsent(cancelled.getResponse().getContentAsString());
        assertEquals(1, jdbcTemplate.queryForObject("SELECT count(*) FROM audit_logs WHERE tenant_id = ? " +
                "AND action = 'WORKFLOW_EXECUTION_CANCELLED' AND resource_id = ?", Integer.class,
                tenantId, instanceId));

        mockMvc.perform(get(INSTANCES + "/{instanceId}/steps", tenantId, instanceId)
                        .session(auditor.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inputData").doesNotExist())
                .andExpect(jsonPath("$.contextData").doesNotExist())
                .andExpect(jsonPath("$.outputData").doesNotExist());
    }

    @Test
    void startsPublishedWorkflowWithIdempotencyAndTenantScopedReadApis() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        String key = "run-" + UUID.randomUUID();
        Map<String, Object> request = startRequest(workflow.workflowId(), Map.of("name", "Annual leave"));

        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.workflowVersionId").value(workflow.versionId().toString()))
                .andReturn();
        String instanceId = objectMapper.readTree(started.getResponse().getContentAsString()).path("id").asString();

        mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(instanceId));
        mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(),
                                Map.of("name", "Different input")))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

        mockMvc.perform(get(INSTANCES + "/{instanceId}", tenantId, instanceId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inputData.name").value("Annual leave"));
        mockMvc.perform(get(INSTANCES, tenantId).session(owner.session()).param("status", "RUNNING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        TestUser otherOwner = createUser();
        UUID otherTenantId = createTenant(otherOwner);
        mockMvc.perform(get(INSTANCES + "/{instanceId}", otherTenantId, instanceId).session(otherOwner.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsTenantScopedStatusCountsIncludingStatusesWithNoInstances() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        startWorkflowInstance(owner, tenantId, workflow);

        mockMvc.perform(get(INSTANCES + "/status-counts", tenantId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].count").value(0))
                .andExpect(jsonPath("$[1].status").value("RUNNING"))
                .andExpect(jsonPath("$[1].count").value(1));

        TestUser otherOwner = createUser();
        UUID otherTenantId = createTenant(otherOwner);
        PublishedWorkflow otherWorkflow = createPublishedWorkflow(otherOwner, otherTenantId);
        startWorkflowInstance(otherOwner, otherTenantId, otherWorkflow);

        mockMvc.perform(get(INSTANCES + "/status-counts", tenantId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].count").value(1));
        mockMvc.perform(get(INSTANCES + "/status-counts", otherTenantId).session(otherOwner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].count").value(1));
    }

    @Test
    void rejectsExcessivelyNestedWorkflowInputBeforePersistingInstance() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        Map<String, Object> definition = new java.util.HashMap<>(startEndDefinition());
        definition.put("inputSchema", Map.of("type", "object", "additionalProperties", true));
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId, definition);
        UUID membershipId = currentMembershipId(owner);
        String idempotencyKey = "deep-input-" + UUID.randomUUID();
        Object nested = "leaf";
        for (int i = 0; i < 16; i++) {
            nested = List.of(nested);
        }

        mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", idempotencyKey).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                startRequest(workflow.workflowId(), Map.of("nested", nested)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_WORKFLOW_INPUT"));

        assertFalse(workflowInstanceRepository.findByTenantIdAndRequestedByMembershipIdAndIdempotencyKey(
                tenantId, membershipId, idempotencyKey).isPresent());
    }

    @Test
    void validatesInputAndEnforcesExecutePermissionAndPublishedWorkflowRequirement() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);

        mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "invalid-input")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", 4)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_WORKFLOW_INPUT"));
        mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "ok")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IDEMPOTENCY_KEY"));

        TestUser employee = createUser();
        UUID membershipId = invite(owner, tenantId, employee);
        acceptInvitation(employee, tenantId, membershipId);
        mockMvc.perform(post(INSTANCES, tenantId).session(employee.session()).with(csrf())
                        .header("Idempotency-Key", "employee-run").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "ok")))))
                .andExpect(status().isForbidden());

        MvcResult newWorkflow = mockMvc.perform(post(WORKFLOWS, tenantId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Unpublished", "triggerType", "MANUAL"))))
                .andExpect(status().isCreated()).andReturn();
        UUID unpublishedId = UUID.fromString(objectMapper.readTree(newWorkflow.getResponse().getContentAsString())
                .path("id").asString());
        mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "unpublished-run").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(unpublishedId, Map.of("name", "ok")))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORKFLOW_NOT_EXECUTABLE"));
    }

    @Test
    void pinsStartedInstanceToExactPublishedVersion() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow first = createPublishedWorkflow(owner, tenantId);
        MvcResult createdRun = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "pin-first").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(first.workflowId(), Map.of("name", "first")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(createdRun.getResponse().getContentAsString())
                .path("id").asString());

        MvcResult draft = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions", tenantId, first.workflowId())
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("sourceVersionId", first.versionId()))))
                .andExpect(status().isCreated()).andReturn();
        UUID secondVersionId = UUID.fromString(objectMapper.readTree(draft.getResponse().getContentAsString())
                .path("id").asString());
        updateDefinition(owner, tenantId, first.workflowId(), secondVersionId);
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/publish",
                        tenantId, first.workflowId(), secondVersionId).session(owner.session()).with(csrf()))
                .andExpect(status().isOk());

        mockMvc.perform(get(INSTANCES + "/{instanceId}", tenantId, instanceId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workflowVersionId").value(first.versionId().toString()));
        assertNotEquals(first.versionId(), secondVersionId);
    }

    @Test
    void cancelsActiveInstanceAndRejectsRepeatedCancellation() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "cancel-run").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "cancel")))))
                .andExpect(status().isCreated()).andReturn();
        String instanceId = objectMapper.readTree(started.getResponse().getContentAsString()).path("id").asString();

        mockMvc.perform(post(INSTANCES + "/{instanceId}/cancel", tenantId, instanceId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(post(INSTANCES + "/{instanceId}/cancel", tenantId, instanceId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORKFLOW_INSTANCE_NOT_CANCELLABLE"));
    }

    @Test
    void cancellingClaimedExecutionClosesAttemptAndFencesLateResult() throws Exception {
        drainPendingWork();
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "cancel-claimed-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "run")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());
        WorkflowExecutionClaim claim = executionClaimService.claimNext().orElseThrow();

        mockMvc.perform(post(INSTANCES + "/{instanceId}/cancel", tenantId, instanceId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));

        var execution = stepExecutionRepository.findByTenantIdAndWorkflowInstanceIdOrderByCreatedAtAsc(
                tenantId, instanceId).getFirst();
        var attempts = stepAttemptRepository.findByTenantIdAndStepExecutionIdOrderByAttemptNumberAsc(
                tenantId, execution.getId());
        assertEquals("CANCELLED", execution.getStatus().name());
        assertEquals("CANCELLED", attempts.getFirst().getStatus().name());
        assertFalse(executionFinalizer.finalizeResult(claim,
                StepProcessingResult.failure("LATE_RESULT", "Stale result", true)));
    }

    @Test
    void cancellingApprovalWaitCancelsPendingTaskAndPreventsDecision() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId, approvalWorkflowDefinition());
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "cancel-approval-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "approval")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());

        drainPendingWork();
        MvcResult pendingTasks = mockMvc.perform(get("/api/v1/tenants/{tenantId}/approval-tasks", tenantId)
                        .session(owner.session()))
                .andExpect(status().isOk()).andReturn();
        UUID taskId = UUID.fromString(objectMapper.readTree(pendingTasks.getResponse().getContentAsString())
                .path("content").get(0).path("id").asString());

        mockMvc.perform(post(INSTANCES + "/{instanceId}/cancel", tenantId, instanceId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/approval-tasks/{taskId}", tenantId, taskId)
                        .session(owner.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/approval-tasks/{taskId}/approve", tenantId, taskId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("comment", "Too late"))))
                .andExpect(status().isConflict());
    }

    @Test
    void dispatchesStartToEndAndPersistsStepAttempts() throws Exception {
        drainPendingWork();
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "dispatch-end-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "run")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());

        assertTrue(executionDispatcher.dispatchOne());
        assertTrue(executionDispatcher.dispatchOne());
        assertFalse(executionDispatcher.dispatchOne());
        mockMvc.perform(get(INSTANCES + "/{instanceId}", tenantId, instanceId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.outputData.name").value("run"));
        var executions = stepExecutionRepository.findByTenantIdAndWorkflowInstanceIdOrderByCreatedAtAsc(
                tenantId, instanceId);
        assertEquals(2, executions.size());
        assertTrue(executions.stream().allMatch(execution -> execution.getStatus().name().equals("SUCCEEDED")));
        assertEquals(2, stepAttemptRepository.findByTenantIdAndStepExecutionIdOrderByAttemptNumberAsc(
                tenantId, executions.getFirst().getId()).size()
                + stepAttemptRepository.findByTenantIdAndStepExecutionIdOrderByAttemptNumberAsc(
                tenantId, executions.getLast().getId()).size());
    }

    @Test
    void claimsAnExecutionOnlyOnce() throws Exception {
        drainPendingWork();
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "claim-once-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "run")))))
                .andExpect(status().isCreated());

        assertTrue(executionClaimService.claimNext().isPresent());
        assertTrue(executionClaimService.claimNext().isEmpty());
    }

    @Test
    void retriesFailuresWithinTheConfiguredAttemptLimit() throws Exception {
        drainPendingWork();
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "retry-run-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "run")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());

        WorkflowExecutionClaim firstClaim = executionClaimService.claimNext().orElseThrow();
        UUID executionId = firstClaim.executionId();
        assertTrue(executionFinalizer.finalizeResult(firstClaim,
                StepProcessingResult.failure("TEMPORARY_FAILURE", "Temporary failure", true)));

        for (int attempt = 2; attempt <= 3; attempt++) {
            jdbcTemplate.update("UPDATE step_executions SET available_at = CURRENT_TIMESTAMP - INTERVAL '1 second' " +
                    "WHERE id = ?", executionId);
            WorkflowExecutionClaim claim = executionClaimService.claimNext().orElseThrow();
            assertEquals(attempt, claim.attemptNumber());
            assertTrue(executionFinalizer.finalizeResult(claim,
                    StepProcessingResult.failure("TEMPORARY_FAILURE", "Temporary failure", true)));
        }

        var execution = stepExecutionRepository.findByTenantIdAndWorkflowInstanceIdOrderByCreatedAtAsc(
                tenantId, instanceId).getFirst();
        assertEquals("FAILED", execution.getStatus().name());
        assertEquals("RETRY_EXHAUSTED", execution.getErrorCode());
        assertEquals("FAILED", workflowInstanceRepository.findByTenantIdAndId(tenantId, instanceId)
                .orElseThrow().getStatus().name());
        assertEquals(1, countWorkflowAuditEvents(tenantId, instanceId, "WORKFLOW_EXECUTION_FAILED"));
        assertEquals(3, stepAttemptRepository.findByTenantIdAndStepExecutionIdOrderByAttemptNumberAsc(
                tenantId, executionId).size());
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/workflow-instances/{instanceId}/steps", tenantId, instanceId)
                        .session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].failureCategory").value("RETRY_EXHAUSTED"))
                .andExpect(jsonPath("$.steps[0].retryable").value(false))
                .andExpect(jsonPath("$.steps[0].attempts.length()").value(3))
                .andExpect(jsonPath("$.steps[0].attempts[0].attemptNumber").value(1))
                .andExpect(jsonPath("$.steps[0].attempts[0].failureCategory").value("INFRASTRUCTURE_ERROR"))
                .andExpect(jsonPath("$.steps[0].attempts[0].retryable").value(true))
                .andExpect(jsonPath("$.steps[0].attempts[2].attemptNumber").value(3));
    }

    @Test
    void recoversExpiredLeasesAndRejectsStaleFinalization() throws Exception {
        drainPendingWork();
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "recovery-run-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "run")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());

        WorkflowExecutionClaim expiredClaim = executionClaimService.claimNext().orElseThrow();
        jdbcTemplate.update("UPDATE step_executions SET lease_expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second' " +
                "WHERE id = ?", expiredClaim.executionId());

        assertTrue(executionRecoveryService.recoverExpiredLeases() >= 1);
        var execution = stepExecutionRepository.findByTenantIdAndWorkflowInstanceIdOrderByCreatedAtAsc(
                tenantId, instanceId).getFirst();
        assertEquals("READY", execution.getStatus().name());
        assertEquals("TIMED_OUT", stepAttemptRepository.findByTenantIdAndStepExecutionIdOrderByAttemptNumberAsc(
                tenantId, execution.getId()).getFirst().getStatus().name());
        assertFalse(executionFinalizer.finalizeResult(expiredClaim,
                StepProcessingResult.failure("LATE_RESULT", "Stale result", true)));
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/workflow-instances/{instanceId}/steps", tenantId, instanceId)
                        .session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].failureCategory").value("TIMEOUT"))
                .andExpect(jsonPath("$.steps[0].attempts[0].failureCategory").value("TIMEOUT"));
    }

    @Test
    void executesTaskContextUpdatesAndConditionDefaultRouting() throws Exception {
        drainPendingWork();
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId, conditionWorkflowDefinition("APPROVED"));
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "condition-route-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "run")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());

        int dispatchedSteps = 0;
        while (dispatchedSteps < 25 && executionDispatcher.dispatchOne()) dispatchedSteps++;
        assertTrue(dispatchedSteps > 0);
        mockMvc.perform(get(INSTANCES + "/{instanceId}", tenantId, instanceId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.outputData.approvalStatus").value("PENDING"))
                .andExpect(jsonPath("$.outputData.route").value("default"));
    }

    @Test
    void executesFirstMatchingConditionRoute() throws Exception {
        drainPendingWork();
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId, conditionWorkflowDefinition("PENDING"));
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "condition-match-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "run")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());

        for (int i = 0; i < 25; i++) {
            if (workflowInstanceRepository.findByTenantIdAndId(tenantId, instanceId)
                    .orElseThrow().getStatus() != WorkflowInstanceStatus.RUNNING) break;
            assertTrue(executionDispatcher.dispatchOne());
        }
        mockMvc.perform(get(INSTANCES + "/{instanceId}", tenantId, instanceId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.outputData.route").value("matched"));
        assertEquals(1, countWorkflowAuditEvents(tenantId, instanceId, "WORKFLOW_EXECUTION_COMPLETED"));
    }

    @Test
    void rejectsConditionWithoutDefaultRouteBeforePublication() throws Exception {
        drainPendingWork();
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        MvcResult created = mockMvc.perform(post(WORKFLOWS, tenantId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Runtime workflow", "triggerType", "MANUAL"))))
                .andExpect(status().isCreated()).andReturn();
        UUID workflowId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
                .path("id").asString());
        MvcResult versions = mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions", tenantId, workflowId)
                        .session(owner.session()))
                .andExpect(status().isOk()).andReturn();
        UUID versionId = UUID.fromString(objectMapper.readTree(versions.getResponse().getContentAsString())
                .get(0).path("id").asString());
        updateDefinition(owner, tenantId, workflowId, versionId, noMatchWorkflowDefinition());

        MvcResult validation = mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/validation",
                        tenantId, workflowId, versionId).session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false)).andReturn();
        boolean hasMissingDefaultIssue = false;
        for (var issue : objectMapper.readTree(validation.getResponse().getContentAsString()).path("issues")) {
            if ("CONDITION_DEFAULT_REQUIRED".equals(issue.path("code").asText())) {
                hasMissingDefaultIssue = true;
                break;
            }
        }
        assertTrue(hasMissingDefaultIssue);
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/publish", tenantId, workflowId, versionId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WORKFLOW_VALIDATION_FAILED"));
    }

    @Test
    void concurrentIdenticalStartsReturnTheSameInstance() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        String key = "concurrent-" + UUID.randomUUID();
        Map<String, Object> request = startRequest(workflow.workflowId(), Map.of("name", "same"));

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> startAtSameTime(owner, tenantId, key, request, ready, start));
            var second = executor.submit(() -> startAtSameTime(owner, tenantId, key, request, ready, start));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            List<String> ids = List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
            assertEquals(ids.getFirst(), ids.getLast());
        }
    }

    @Test
    void concurrentCancellationWaitsForClaimAndCancelsTheActiveAttempt() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "cancel-claim-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(),
                                Map.of("name", "cancel race")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());

        CountDownLatch claimPrepared = new CountDownLatch(1);
        CountDownLatch releaseClaim = new CountDownLatch(1);
        CountDownLatch cancellationStarted = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var claim = executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                assertTrue(executionClaimService.claimNext().isPresent());
                claimPrepared.countDown();
                try {
                    assertTrue(releaseClaim.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(exception);
                }
            }));

            assertTrue(claimPrepared.await(10, TimeUnit.SECONDS));
            var cancellation = executor.submit(() -> {
                cancellationStarted.countDown();
                return mockMvc.perform(post(INSTANCES + "/{instanceId}/cancel", tenantId, instanceId)
                                .session(owner.session()).with(csrf()))
                        .andReturn();
            });
            try {
                assertTrue(cancellationStarted.await(10, TimeUnit.SECONDS));
                assertTrue(awaitStepExecutionLockWait(), "Cancellation should wait for the in-flight claim.");
            } finally {
                releaseClaim.countDown();
            }

            claim.get(15, TimeUnit.SECONDS);
            MvcResult cancelled = cancellation.get(15, TimeUnit.SECONDS);
            assertEquals(200, cancelled.getResponse().getStatus());
        }

        assertEquals("CANCELLED", workflowInstanceRepository.findByTenantIdAndId(tenantId, instanceId)
                .orElseThrow().getStatus().name());
        var step = stepExecutionRepository.findByTenantIdAndWorkflowInstanceIdOrderByCreatedAtAsc(tenantId, instanceId)
                .getFirst();
        assertEquals("CANCELLED", step.getStatus().name());
        assertEquals("CANCELLED", stepAttemptRepository
                .findByTenantIdAndStepExecutionIdAndAttemptNumber(tenantId, step.getId(), step.getAttemptCount())
                .orElseThrow().getStatus().name());
    }

    @Test
    void roleAssignedApprovalResumesWorkflowAndRecordsDecisionHistory() throws Exception {
        TestUser owner = createUser();
        TestUser outsider = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId, approvalWorkflowDefinition());
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "approval-run-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "approval")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());

        drainPendingWork();
        mockMvc.perform(get(INSTANCES + "/{instanceId}", tenantId, instanceId).session(owner.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("WAITING_FOR_APPROVAL"));
        MvcResult pendingTasks = mockMvc.perform(get("/api/v1/tenants/{tenantId}/approval-tasks", tenantId)
                        .session(owner.session()))
                .andExpect(status().isOk()).andReturn();
        UUID taskId = UUID.fromString(objectMapper.readTree(pendingTasks.getResponse().getContentAsString())
                .path("content").get(0).path("id").asString());

        mockMvc.perform(get("/api/v1/tenants/{tenantId}/approval-tasks/{taskId}", tenantId, taskId)
                        .session(outsider.session()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/approval-tasks/{taskId}/approve", tenantId, taskId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("comment", "   "))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        MvcResult decisions = mockMvc.perform(get("/api/v1/tenants/{tenantId}/approval-tasks/{taskId}/decisions", tenantId, taskId)
                        .session(owner.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].decision").value("APPROVED")).andReturn();
        assertTrue(objectMapper.readTree(decisions.getResponse().getContentAsString()).get(0).get("comment").isNull());
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/approval-tasks/{taskId}/approve", tenantId, taskId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("comment", "Duplicate"))))
                .andExpect(status().isConflict());

        drainPendingWork();
        mockMvc.perform(get(INSTANCES + "/{instanceId}", tenantId, instanceId).session(owner.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void rejectedApprovalFailsWorkflowAndRecordsRejection() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId, approvalWorkflowDefinition());
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "approval-reject-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "approval")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());

        drainPendingWork();
        MvcResult pendingTasks = mockMvc.perform(get("/api/v1/tenants/{tenantId}/approval-tasks", tenantId)
                        .session(owner.session()))
                .andExpect(status().isOk()).andReturn();
        UUID taskId = UUID.fromString(objectMapper.readTree(pendingTasks.getResponse().getContentAsString())
                .path("content").get(0).path("id").asString());

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/approval-tasks/{taskId}/reject", tenantId, taskId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("comment", "Rejected"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        mockMvc.perform(get(INSTANCES + "/{instanceId}", tenantId, instanceId).session(owner.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("FAILED"));
        assertEquals(1, countWorkflowAuditEvents(tenantId, instanceId, "WORKFLOW_EXECUTION_FAILED"));
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/approval-tasks/{taskId}/decisions", tenantId, taskId)
                        .session(owner.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].decision").value("REJECTED"));
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/workflow-instances/{instanceId}/steps", tenantId, instanceId)
                        .session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[1].stepKey").value("approval"))
                .andExpect(jsonPath("$.steps[1].failureCategory").value("APPROVAL_REJECTED"));
    }

    @Test
    void explainsPersistedFailureWithSeparateEvidenceAndForwardsCorrelationId() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "failure-explain-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "run")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());
        WorkflowExecutionClaim claim = executionClaimService.claimNext().orElseThrow();
        assertTrue(executionFinalizer.finalizeResult(claim,
                StepProcessingResult.failure("APPROVER_NOT_FOUND", "Failure for person@example.com", false)));

        String question = "Why did this workflow fail?";
        String correlationId = "6b53d278-1ac1-4f4d-b132-0582fccd8cd9";
        when(aiServiceClient.explainFailure(eq(question), anyMap(), eq(correlationId))).thenReturn("""
                {"explanation":"The persisted failure is an application error.",
                 "confirmedFacts":["The step failed with APPROVER_NOT_FOUND."],
                 "possibleCauses":["The required approver may be unavailable."],
                 "correctiveSuggestions":["Review the approval assignment configuration."],
                 "referencedEvidenceIds":[],"limitations":[]}
                """);

        MvcResult explained = mockMvc.perform(post(INSTANCES + "/{instanceId}/ai-failure-explanation",
                                tenantId, instanceId)
                        .session(owner.session()).with(csrf()).header("X-Correlation-ID", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("question", question))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evidence.status").value("FAILED"))
                .andExpect(jsonPath("$.evidence.steps[0].errorCode").value("APPROVER_NOT_FOUND"))
                .andExpect(jsonPath("$.evidence.steps[0].failureCategory").value("APPLICATION_ERROR"))
                .andExpect(jsonPath("$.confirmedFacts[0]").value("The step failed with APPROVER_NOT_FOUND."))
                .andExpect(jsonPath("$.possibleCauses[0]").exists())
                .andExpect(jsonPath("$.correctiveSuggestions[0]").exists())
                .andReturn();

        assertEquals(correlationId, explained.getResponse().getHeader("X-Correlation-ID"));
        assertFalse(explained.getResponse().getContentAsString().contains("person@example.com"));
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Map<String, Object>> contextCaptor =
                org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(aiServiceClient).explainFailure(eq(question), contextCaptor.capture(), eq(correlationId));
        assertFalse(contextCaptor.getValue().toString().contains("person@example.com"));
        assertTrue(contextCaptor.getValue().toString().contains("[REDACTED_EMAIL]"));
        assertFalse(contextCaptor.getValue().toString().contains("inputData"));
    }

    @Test
    void protectsFailureEvidenceAndRejectsMissingOrNonFailedExecutions() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "failure-access-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "run")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());
        String explanationPath = INSTANCES + "/{instanceId}/ai-failure-explanation";
        String evidencePath = INSTANCES + "/{instanceId}/steps";

        mockMvc.perform(get(evidencePath, tenantId, instanceId)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(explanationPath, tenantId, UUID.randomUUID()).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"Why?\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(explanationPath, tenantId, instanceId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"Why?\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORKFLOW_INSTANCE_NOT_FAILED"));

        TestUser otherOwner = createUser();
        UUID otherTenantId = createTenant(otherOwner);
        mockMvc.perform(get(evidencePath, otherTenantId, instanceId).session(otherOwner.session()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(explanationPath, otherTenantId, instanceId).session(otherOwner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"Why?\"}"))
                .andExpect(status().isNotFound());
        verifyNoInteractions(aiServiceClient);
    }

    @Test
    void workflowAnalyticsRequiresRunReadAndRejectsUnboundedFilters() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        String analyticsPath = WORKFLOWS + "/{workflowId}/analytics";

        mockMvc.perform(get(analyticsPath, tenantId, workflow.workflowId()))
                .andExpect(status().isUnauthorized());

        TestUser member = createUser();
        UUID membershipId = invite(owner, tenantId, member);
        acceptInvitation(member, tenantId, membershipId);
        mockMvc.perform(get(analyticsPath, tenantId, workflow.workflowId()).session(member.session()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get(analyticsPath, tenantId, workflow.workflowId()).session(owner.session())
                        .param("from", "2026-01-02T00:00:00Z").param("to", "2026-01-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ANALYTICS_WINDOW"));
        mockMvc.perform(get(analyticsPath, tenantId, workflow.workflowId()).session(owner.session())
                        .param("page", "0").param("size", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ANALYTICS_PAGE"));

        mockMvc.perform(get(analyticsPath, tenantId, workflow.workflowId()).session(owner.session())
                        .param("versionId", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get(analyticsPath, tenantId, workflow.workflowId()).session(owner.session())
                        .param("versionId", workflow.versionId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sampleCounts.totalExecutions").value(0))
                .andExpect(jsonPath("$.sampleCounts.completed").value(0))
                .andExpect(jsonPath("$.workflowDuration.sampleCount").value(0))
                .andExpect(jsonPath("$.stepMetrics.content").isEmpty());
    }

    @Test
    void rejectsFailureExplanationWithUnknownEvidenceReferences() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId);
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "failure-reference-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "run")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());
        WorkflowExecutionClaim claim = executionClaimService.claimNext().orElseThrow();
        assertTrue(executionFinalizer.finalizeResult(claim,
                StepProcessingResult.failure("APPROVER_NOT_FOUND", "The approver is unavailable.", false)));
        when(aiServiceClient.explainFailure(anyString(), anyMap(), anyString())).thenReturn("""
                {"explanation":"The failed step has evidence.","confirmedFacts":[],"possibleCauses":[],
                 "correctiveSuggestions":[],"referencedEvidenceIds":["unknown-evidence"],"limitations":[]}
                """);

        MvcResult response = mockMvc.perform(post(INSTANCES + "/{instanceId}/ai-failure-explanation",
                        tenantId, instanceId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"Why?\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("AI_SERVICE_INVALID_RESPONSE"))
                .andReturn();
        assertFalse(response.getResponse().getContentAsString().contains("unknown-evidence"));
    }

    @Test
    void approvalDecisionTreatsWhitespaceOnlyCommentAsAbsent() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        PublishedWorkflow workflow = createPublishedWorkflow(owner, tenantId, approvalWorkflowDefinition());
        MvcResult started = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "approval-blank-comment-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(), Map.of("name", "approval")))))
                .andExpect(status().isCreated()).andReturn();
        UUID instanceId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .path("id").asString());

        drainPendingWork();
        MvcResult pendingTasks = mockMvc.perform(get("/api/v1/tenants/{tenantId}/approval-tasks", tenantId)
                        .session(owner.session()))
                .andExpect(status().isOk()).andReturn();
        UUID taskId = UUID.fromString(objectMapper.readTree(pendingTasks.getResponse().getContentAsString())
                .path("content").get(0).path("id").asString());

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/approval-tasks/{taskId}/approve", tenantId, taskId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("comment", "   "))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));

        var decision = approvalDecisionRepository.findByTenantIdAndApprovalTaskIdOrderByDecidedAtAsc(tenantId, taskId)
                .getFirst();
        assertNull(decision.getComment());
    }

    private String startAtSameTime(TestUser owner, UUID tenantId, String key, Map<String, Object> request,
                                   CountDownLatch ready, CountDownLatch start) {
        ready.countDown();
        try {
            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting to start concurrent workflow requests.");
            }
            MvcResult result = mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                            .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andReturn();
            if (result.getResponse().getStatus() != 200 && result.getResponse().getStatus() != 201) {
                throw new IllegalStateException("Workflow start failed with HTTP " + result.getResponse().getStatus());
            }
            return objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asString();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private PublishedWorkflow createPublishedWorkflow(TestUser owner, UUID tenantId) throws Exception {
        return createPublishedWorkflow(owner, tenantId, startEndDefinition());
    }

    private PublishedWorkflow createPublishedWorkflow(TestUser owner, UUID tenantId,
                                                      Map<String, Object> definition) throws Exception {
        MvcResult created = mockMvc.perform(post(WORKFLOWS, tenantId).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Runtime workflow", "triggerType", "MANUAL"))))
                .andExpect(status().isCreated()).andReturn();
        UUID workflowId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
                .path("id").asString());
        MvcResult versions = mockMvc.perform(get(WORKFLOWS + "/{workflowId}/versions", tenantId, workflowId)
                        .session(owner.session()))
                .andExpect(status().isOk()).andReturn();
        UUID versionId = UUID.fromString(objectMapper.readTree(versions.getResponse().getContentAsString())
                .get(0).path("id").asString());
        updateDefinition(owner, tenantId, workflowId, versionId, definition);
        mockMvc.perform(post(WORKFLOWS + "/{workflowId}/versions/{versionId}/publish", tenantId, workflowId, versionId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isOk());
        return new PublishedWorkflow(workflowId, versionId);
    }

    private void updateDefinition(TestUser owner, UUID tenantId, UUID workflowId, UUID versionId) throws Exception {
        updateDefinition(owner, tenantId, workflowId, versionId, startEndDefinition());
    }

    private void updateDefinition(TestUser owner, UUID tenantId, UUID workflowId, UUID versionId,
                                  Map<String, Object> definition) throws Exception {
        mockMvc.perform(put(WORKFLOWS + "/{workflowId}/versions/{versionId}/definition", tenantId, workflowId, versionId)
                        .session(owner.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(definition)))
                .andExpect(status().isOk());
    }

    private static Map<String, Object> startEndDefinition() {
        Map<String, Object> stepStart = Map.of("stepKey", "start", "name", "Start", "type", "START",
                "configuration", Map.of());
        Map<String, Object> stepEnd = Map.of("stepKey", "end", "name", "End", "type", "END",
                "configuration", Map.of());
        Map<String, Object> definition = Map.of("triggerType", "MANUAL",
                "inputSchema", Map.of("type", "object", "properties", Map.of("name", Map.of("type", "string")),
                        "required", List.of("name"), "additionalProperties", false),
                "definitionMetadata", Map.of(), "steps", List.of(stepStart, stepEnd),
                "transitions", List.of(Map.of("sourceStepKey", "start", "targetStepKey", "end", "priority", 0)));
        return definition;
    }

    private static Map<String, Object> conditionWorkflowDefinition(String conditionValue) {
        List<Map<String, Object>> steps = List.of(
                step("start", "START", Map.of()),
                step("set-status", "TASK", Map.of("key", "approvalStatus", "value", "PENDING")),
                step("condition", "CONDITION", Map.of()),
                step("matched", "TASK", Map.of("key", "route", "value", "matched")),
                step("default", "TASK", Map.of("key", "route", "value", "default")),
                step("matched-end", "END", Map.of()),
                step("default-end", "END", Map.of()));
        List<Map<String, Object>> transitions = List.of(
                Map.of("sourceStepKey", "start", "targetStepKey", "set-status", "priority", 0),
                Map.of("sourceStepKey", "set-status", "targetStepKey", "condition", "priority", 0),
                Map.of("sourceStepKey", "condition", "targetStepKey", "matched", "priority", 0,
                        "condition", Map.of("path", "approvalStatus", "operator", "EQUALS", "value", conditionValue)),
                Map.of("sourceStepKey", "condition", "targetStepKey", "default", "priority", 1),
                Map.of("sourceStepKey", "matched", "targetStepKey", "matched-end", "priority", 0),
                Map.of("sourceStepKey", "default", "targetStepKey", "default-end", "priority", 0));
        return Map.of("triggerType", "MANUAL", "inputSchema",
                Map.of("type", "object", "properties", Map.of("name", Map.of("type", "string")),
                        "required", List.of("name"), "additionalProperties", false),
                "definitionMetadata", Map.of(), "steps", steps, "transitions", transitions);
    }

    private static Map<String, Object> noMatchWorkflowDefinition() {
        List<Map<String, Object>> steps = List.of(
                step("start", "START", Map.of()),
                step("set-status", "TASK", Map.of("key", "approved", "value", false)),
                step("condition", "CONDITION", Map.of()),
                step("approved", "TASK", Map.of("key", "result", "value", "approved")),
                step("end", "END", Map.of()));
        List<Map<String, Object>> transitions = List.of(
                Map.of("sourceStepKey", "start", "targetStepKey", "set-status", "priority", 0),
                Map.of("sourceStepKey", "set-status", "targetStepKey", "condition", "priority", 0),
                Map.of("sourceStepKey", "condition", "targetStepKey", "approved", "priority", 0,
                        "condition", Map.of("path", "approved", "operator", "EQUALS", "value", true)),
                Map.of("sourceStepKey", "approved", "targetStepKey", "end", "priority", 0));
        return Map.of("triggerType", "MANUAL", "inputSchema",
                Map.of("type", "object", "properties", Map.of("name", Map.of("type", "string")),
                        "required", List.of("name"), "additionalProperties", false),
                "definitionMetadata", Map.of(), "steps", steps, "transitions", transitions);
    }

    private static Map<String, Object> approvalWorkflowDefinition() {
        List<Map<String, Object>> steps = List.of(
                step("start", "START", Map.of()),
                step("approval", "APPROVAL", Map.of("assigneeStrategy", "ROLE", "roleCode", "TENANT_ADMIN",
                        "selfApprovalAllowed", true)),
                step("end", "END", Map.of()));
        List<Map<String, Object>> transitions = List.of(
                Map.of("sourceStepKey", "start", "targetStepKey", "approval", "priority", 0),
                Map.of("sourceStepKey", "approval", "targetStepKey", "end", "priority", 0));
        return Map.of("triggerType", "MANUAL", "inputSchema",
                Map.of("type", "object", "properties", Map.of("name", Map.of("type", "string")),
                        "required", List.of("name"), "additionalProperties", false),
                "definitionMetadata", Map.of(), "steps", steps, "transitions", transitions);
    }

    private static Map<String, Object> step(String key, String type, Map<String, Object> configuration) {
        return Map.of("stepKey", key, "name", key, "type", type, "configuration", configuration);
    }

    private void grantBuiltInRole(TestUser administrator, TestUser target, UUID tenantId, String roleCode)
            throws Exception {
        UUID membershipId = invite(administrator, tenantId, target);
        acceptInvitation(target, tenantId, membershipId);
        UUID roleId = jdbcTemplate.queryForObject("SELECT id FROM roles WHERE tenant_id = ? AND code = ?",
                UUID.class, tenantId, roleCode);
        jdbcTemplate.update("""
                INSERT INTO membership_roles (tenant_id, membership_id, role_id, assigned_by_membership_id)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (membership_id, role_id) DO NOTHING
                """, tenantId, membershipId, roleId, currentMembershipId(administrator));
    }

    private void assertPayloadVisible(TestUser actor, UUID tenantId, UUID instanceId, String inputSecret,
                                      String contextSecret, String outputSecret) throws Exception {
        MvcResult result = mockMvc.perform(get(INSTANCES + "/{instanceId}", tenantId, instanceId)
                        .session(actor.session()))
                .andExpect(status().isOk()).andReturn();
        var response = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(inputSecret, response.path("inputData").path("name").asString());
        assertEquals(contextSecret, response.path("contextData").path("secret").asString());
        assertEquals(outputSecret, response.path("outputData").path("secret").asString());
    }

    private int countPayloadAccessEvents(UUID tenantId, UUID instanceId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM audit_logs WHERE tenant_id = ? " +
                "AND action = 'WORKFLOW_EXECUTION_PAYLOAD_ACCESSED' AND resource_id = ?", Integer.class,
                tenantId, instanceId);
    }

    private int countWorkflowAuditEvents(UUID tenantId, UUID instanceId, String eventType) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM audit_logs WHERE tenant_id = ? " +
                "AND action = ? AND resource_id = ?", Integer.class, tenantId, eventType, instanceId);
    }

    private void assertPayloadHidden(TestUser actor, UUID tenantId, UUID instanceId) throws Exception {
        MvcResult result = mockMvc.perform(get(INSTANCES + "/{instanceId}", tenantId, instanceId)
                        .session(actor.session()))
                .andExpect(status().isOk()).andReturn();
        assertPayloadFieldsAbsent(result.getResponse().getContentAsString());
    }

    private void assertPayloadFieldsAbsent(String content) throws Exception {
        var response = objectMapper.readTree(content);
        assertFalse(response.has("inputData"));
        assertFalse(response.has("contextData"));
        assertFalse(response.has("outputData"));
    }

    private void drainPendingWork() {
        for (int i = 0; i < 1_000; i++) {
            if (!executionDispatcher.dispatchOne()) return;
        }
        throw new AssertionError("Workflow dispatch did not drain pending test work.");
    }

    private void startWorkflowInstance(TestUser owner, UUID tenantId, PublishedWorkflow workflow) throws Exception {
        mockMvc.perform(post(INSTANCES, tenantId).session(owner.session()).with(csrf())
                                 .header("Idempotency-Key", "status-count-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startRequest(workflow.workflowId(),
                                Map.of("name", "Status count")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RUNNING"));
    }

    private boolean awaitStepExecutionLockWait() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Integer waiting = jdbcTemplate.queryForObject("select count(*) from pg_stat_activity " +
                    "where wait_event_type = 'Lock' and query ilike '%step_executions%'", Integer.class);
            if (waiting != null && waiting > 0) return true;
            Thread.sleep(25);
        }
        return false;
    }

    private static Map<String, Object> startRequest(UUID workflowId, Map<String, Object> input) {
        return Map.of("workflowId", workflowId, "inputData", input);
    }

    private record PublishedWorkflow(UUID workflowId, UUID versionId) {
    }
}
