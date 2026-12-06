package com.flowforge.backend.workflow;

import com.flowforge.backend.integration.PostgresIntegrationTest;
import com.flowforge.backend.workflow.entity.ApprovalDecision;
import com.flowforge.backend.workflow.entity.ApprovalDecisionType;
import com.flowforge.backend.workflow.entity.ApprovalTask;
import com.flowforge.backend.workflow.entity.StepAttempt;
import com.flowforge.backend.workflow.entity.StepExecution;
import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.repository.ApprovalDecisionRepository;
import com.flowforge.backend.workflow.repository.ApprovalTaskRepository;
import com.flowforge.backend.workflow.repository.StepAttemptRepository;
import com.flowforge.backend.workflow.repository.StepExecutionRepository;
import com.flowforge.backend.workflow.repository.WorkflowInstanceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.Rollback;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
@Rollback
class WorkflowRuntimePersistenceIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private WorkflowInstanceRepository instanceRepository;

    @Autowired
    private StepExecutionRepository stepExecutionRepository;

    @Autowired
    private StepAttemptRepository stepAttemptRepository;

    @Autowired
    private ApprovalTaskRepository approvalTaskRepository;

    @Autowired
    private ApprovalDecisionRepository approvalDecisionRepository;

    @Test
    void persistsRuntimeEntitiesAndScopesInstanceLookupByTenant() {
        Fixture fixture = createFixture();
        Instant now = Instant.now();
        WorkflowInstance instance = instanceRepository.saveAndFlush(new WorkflowInstance(fixture.tenantId(),
                fixture.workflowId(), fixture.versionId(), fixture.requesterMembershipId(), Map.of("amount", 12),
                "request-1"));
        instance.start(now);
        instance.updateContext(Map.of("amount", 12, "status", "STARTED"));
        instanceRepository.saveAndFlush(instance);

        StepExecution execution = stepExecutionRepository.saveAndFlush(new StepExecution(fixture.tenantId(),
                instance.getId(), fixture.versionId(), fixture.stepId(), instance.getContextData()));
        UUID lease = UUID.randomUUID();
        execution.claim(lease, now, now.plusSeconds(60));
        stepExecutionRepository.saveAndFlush(execution);
        StepAttempt attempt = stepAttemptRepository.saveAndFlush(new StepAttempt(fixture.tenantId(),
                execution.getId(), 1, now));
        attempt.succeed(Map.of("result", "ok"), now.plusSeconds(1));
        stepAttemptRepository.saveAndFlush(attempt);

        ApprovalTask task = approvalTaskRepository.saveAndFlush(new ApprovalTask(fixture.tenantId(),
                execution.getId(), fixture.approverMembershipId(), null, null));
        task.decide(ApprovalDecisionType.APPROVED, now.plusSeconds(2));
        approvalTaskRepository.saveAndFlush(task);
        approvalDecisionRepository.saveAndFlush(new ApprovalDecision(fixture.tenantId(), task.getId(),
                fixture.approverMembershipId(), ApprovalDecisionType.APPROVED, "Reviewed", now.plusSeconds(2)));

        assertTrue(instanceRepository.findByTenantIdAndId(fixture.tenantId(), instance.getId()).isPresent());
        assertFalse(instanceRepository.findByTenantIdAndId(fixture.otherTenantId(), instance.getId()).isPresent());
        assertEquals("STARTED", instanceRepository.findByTenantIdAndId(fixture.tenantId(), instance.getId())
                .orElseThrow().getContextData().get("status"));
        assertEquals(1, stepAttemptRepository.findByTenantIdAndStepExecutionIdOrderByAttemptNumberAsc(
                fixture.tenantId(), execution.getId()).size());
        assertTrue(approvalTaskRepository.findByTenantIdAndId(fixture.tenantId(), task.getId()).isPresent());
        assertEquals(1, approvalDecisionRepository.findByTenantIdAndApprovalTaskIdOrderByDecidedAtAsc(
                fixture.tenantId(), task.getId()).size());
    }

    private Fixture createFixture() {
        UUID tenantId = UUID.randomUUID();
        UUID otherTenantId = UUID.randomUUID();
        UUID requesterUserId = UUID.randomUUID();
        UUID approverUserId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UUID requesterMembershipId = UUID.randomUUID();
        UUID approverMembershipId = UUID.randomUUID();
        UUID otherMembershipId = UUID.randomUUID();
        UUID workflowId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        UUID stepId = UUID.randomUUID();

        jdbcTemplate.update("insert into tenants (id, name, slug) values (?, ?, ?)",
                tenantId, "Runtime tenant", "runtime-" + tenantId);
        jdbcTemplate.update("insert into tenants (id, name, slug) values (?, ?, ?)",
                otherTenantId, "Other tenant", "other-" + otherTenantId);
        jdbcTemplate.update("insert into users (id, email, display_name) values (?, ?, ?)",
                requesterUserId, requesterUserId + "@example.test", "Requester");
        jdbcTemplate.update("insert into users (id, email, display_name) values (?, ?, ?)",
                approverUserId, approverUserId + "@example.test", "Approver");
        jdbcTemplate.update("insert into users (id, email, display_name) values (?, ?, ?)",
                otherUserId, otherUserId + "@example.test", "Other user");
        insertMembership(tenantId, requesterMembershipId, requesterUserId);
        insertMembership(tenantId, approverMembershipId, approverUserId);
        insertMembership(otherTenantId, otherMembershipId, otherUserId);
        jdbcTemplate.update("insert into workflow_definitions (id, tenant_id, name, status, created_by_membership_id) " +
                        "values (?, ?, ?, 'PUBLISHED', ?)", workflowId, tenantId, "Runtime", requesterMembershipId);
        jdbcTemplate.update("insert into workflow_versions (id, tenant_id, workflow_definition_id, version_number, " +
                        "status, trigger_type, input_schema, definition_metadata, created_by_membership_id, " +
                        "published_by_membership_id, published_at) values (?, ?, ?, 1, 'PUBLISHED', 'MANUAL', " +
                        "'{}'::jsonb, '{}'::jsonb, ?, ?, now())",
                versionId, tenantId, workflowId, requesterMembershipId, requesterMembershipId);
        jdbcTemplate.update("update workflow_definitions set current_published_version_id = ? where tenant_id = ? " +
                "and id = ?", versionId, tenantId, workflowId);
        jdbcTemplate.update("insert into workflow_steps (id, tenant_id, workflow_version_id, step_key, name, " +
                        "step_type, configuration) values (?, ?, ?, 'end', 'End', 'END', '{}'::jsonb)",
                stepId, tenantId, versionId);
        return new Fixture(tenantId, otherTenantId, requesterMembershipId, approverMembershipId,
                workflowId, versionId, stepId);
    }

    private void insertMembership(UUID tenantId, UUID membershipId, UUID userId) {
        jdbcTemplate.update("insert into tenant_memberships (id, tenant_id, user_id, membership_status, joined_at) " +
                "values (?, ?, ?, 'ACTIVE', now())", membershipId, tenantId, userId);
    }

    private record Fixture(UUID tenantId, UUID otherTenantId, UUID requesterMembershipId,
                           UUID approverMembershipId, UUID workflowId, UUID versionId, UUID stepId) { }
}
