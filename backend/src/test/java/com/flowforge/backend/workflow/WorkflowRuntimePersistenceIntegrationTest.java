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
import com.flowforge.backend.workflow.repository.WorkflowAnalyticsRepository;
import com.flowforge.backend.workflow.repository.WorkflowInstanceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.Rollback;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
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

    @Autowired
    private WorkflowAnalyticsRepository analyticsRepository;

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

    @Test
    void aggregatesExecutionAndApprovalMetricsWithinTenantVersionAndTimeCohort() {
        Fixture fixture = createFixture();
        Instant asOf = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Instant base = asOf.minus(Duration.ofDays(7)).truncatedTo(ChronoUnit.MILLIS);
        List<UUID> stepExecutionIds = new ArrayList<>();

        UUID completedOne = seedInstance(fixture, "COMPLETED", base.plusSeconds(40), base.plusSeconds(40),
                base.plusSeconds(160), "SUCCEEDED", base.plusSeconds(40), base.plusSeconds(160), 1,
                List.of(new AttemptData(1, "SUCCEEDED", base.plusSeconds(40), base.plusSeconds(45))));
        stepExecutionIds.add(stepExecutionId(completedOne));
        UUID completedTwo = seedInstance(fixture, "COMPLETED", base.plusSeconds(60), base.plusSeconds(60),
                base.plusSeconds(300), "SUCCEEDED", base.plusSeconds(60), base.plusSeconds(300), 2,
                List.of(new AttemptData(1, "FAILED", base.plusSeconds(60), base.plusSeconds(61)),
                        new AttemptData(2, "SUCCEEDED", base.plusSeconds(62), base.plusSeconds(72))));
        stepExecutionIds.add(stepExecutionId(completedTwo));
        UUID failed = seedInstance(fixture, "FAILED", base.plusSeconds(120), base.plusSeconds(120),
                base.plusSeconds(180), "FAILED", base.plusSeconds(120), base.plusSeconds(180), 2,
                List.of(new AttemptData(1, "TIMED_OUT", base.plusSeconds(120), base.plusSeconds(122)),
                        new AttemptData(2, "FAILED", base.plusSeconds(123), base.plusSeconds(126))));
        stepExecutionIds.add(stepExecutionId(failed));
        UUID cancelled = seedInstance(fixture, "CANCELLED", base.plusSeconds(180), base.plusSeconds(180),
                base.plusSeconds(240), "CANCELLED", base.plusSeconds(180), base.plusSeconds(240), 0, List.of());
        stepExecutionIds.add(stepExecutionId(cancelled));
        UUID active = seedInstance(fixture, "RUNNING", base.plusSeconds(240), base.plusSeconds(240), null,
                "RUNNING", base.plusSeconds(240), null, 1,
                List.of(new AttemptData(1, "RUNNING", base.plusSeconds(240), null)));
        stepExecutionIds.add(stepExecutionId(active));

        insertApproval(fixture, stepExecutionIds.get(0), "APPROVED", base.plusSeconds(50), base.plusSeconds(80));
        insertApproval(fixture, stepExecutionIds.get(1), "REJECTED", base.plusSeconds(70), base.plusSeconds(160));
        insertApproval(fixture, stepExecutionIds.get(3), "CANCELLED", base.plusSeconds(190), base.plusSeconds(220));
        insertApproval(fixture, stepExecutionIds.get(4), "PENDING", asOf.minusSeconds(180), null);

        Instant from = base;
        Instant to = base.plus(Duration.ofDays(1));
        var summary = analyticsRepository.aggregateInstances(fixture.tenantId(), fixture.workflowId(), from, to,
                fixture.versionId());
        assertEquals(5, summary.totalCount());
        assertEquals(2, summary.completedCount());
        assertEquals(1, summary.failedCount());
        assertEquals(1, summary.cancelledCount());
        assertEquals(1, summary.activeCount());
        assertEquals(2, summary.durationSampleCount());
        assertEquals(180_000.0, summary.averageDurationMs());
        assertEquals(120_000L, summary.minimumDurationMs());
        assertEquals(240_000L, summary.maximumDurationMs());

        var singleSample = analyticsRepository.aggregateInstances(fixture.tenantId(), fixture.workflowId(),
                base.plusSeconds(40), base.plusSeconds(41), fixture.versionId());
        assertEquals(1, singleSample.totalCount());
        assertEquals(120_000.0, singleSample.averageDurationMs());
        var empty = analyticsRepository.aggregateInstances(fixture.otherTenantId(), fixture.workflowId(), from, to,
                fixture.versionId());
        assertEquals(0, empty.totalCount());
        assertEquals(0, empty.durationSampleCount());
        org.junit.jupiter.api.Assertions.assertNull(empty.averageDurationMs());

        var approvals = analyticsRepository.aggregateApprovals(fixture.tenantId(), fixture.workflowId(), from, to,
                fixture.versionId(), asOf);
        assertEquals(2, approvals.decisionCount());
        assertEquals(60_000.0, approvals.averageDecisionWaitMs());
        assertEquals(1, approvals.cancelledCount());
        assertEquals(1, approvals.pendingCount());
        assertEquals(1, approvals.pendingAgeSampleCount());
        assertEquals(180_000.0, approvals.averagePendingAgeMs());

        assertEquals(1, analyticsRepository.countStepMetricGroups(fixture.tenantId(), fixture.workflowId(), from,
                to, fixture.versionId()));
        var step = analyticsRepository.findStepMetrics(fixture.tenantId(), fixture.workflowId(), from, to,
                fixture.versionId(), asOf, 20, 0).getFirst();
        assertEquals(fixture.versionId(), step.workflowVersionId());
        assertEquals(5, step.stepExecutionCount());
        assertEquals(4, step.logicalElapsedSampleCount());
        assertEquals(120_000.0, step.averageLogicalElapsedMs());
        assertEquals(21_000L, step.totalAttemptProcessingMs());
        assertEquals(4_200.0, step.averageAttemptProcessingMs());
        assertEquals(2, step.failedAttemptCount());
        assertEquals(1, step.timedOutAttemptCount());
        assertEquals(2, step.retryCount());
        assertEquals(1, step.cancelledApprovalCount());
        assertEquals(1, step.pendingApprovalCount());

        var trends = analyticsRepository.findExecutionTrends(fixture.tenantId(), fixture.workflowId(), from, to,
                fixture.versionId(), "day");
        assertEquals(1, trends.size());
        assertEquals(5, trends.getFirst().launched());
        assertEquals(2, trends.getFirst().completed());
        assertEquals(1, trends.getFirst().failed());
        assertEquals(1, trends.getFirst().cancelled());
        assertEquals(1, trends.getFirst().active());
        assertTrue(analyticsRepository.findStepMetrics(fixture.otherTenantId(), fixture.workflowId(), from, to,
                fixture.versionId(), asOf, 20, 0).isEmpty());
    }

    private UUID seedInstance(Fixture fixture, String instanceStatus, Instant createdAt, Instant startedAt,
                              Instant completedAt, String stepStatus, Instant stepStartedAt, Instant stepFinishedAt,
                              int attemptCount, List<AttemptData> attempts) {
        UUID instanceId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO workflow_instances (id, tenant_id, workflow_definition_id, workflow_version_id,
                    requested_by_membership_id, status, input_data, started_at, completed_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, '{}'::jsonb, ?, ?, ?, ?)
                """, instanceId, fixture.tenantId(), fixture.workflowId(), fixture.versionId(),
                fixture.requesterMembershipId(), instanceStatus, timestamp(startedAt), timestamp(completedAt),
                timestamp(createdAt), timestamp(createdAt));
        UUID executionId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO step_executions (id, tenant_id, workflow_instance_id, workflow_version_id,
                    workflow_step_id, status, attempt_count, started_at, finished_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, executionId, fixture.tenantId(), instanceId, fixture.versionId(), fixture.stepId(), stepStatus,
                attemptCount, timestamp(stepStartedAt), timestamp(stepFinishedAt));
        for (AttemptData attempt : attempts) {
            jdbcTemplate.update("""
                    INSERT INTO step_attempts (tenant_id, step_execution_id, attempt_number, status, started_at,
                        finished_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, fixture.tenantId(), executionId, attempt.number(), attempt.status(),
                    timestamp(attempt.startedAt()), timestamp(attempt.finishedAt()));
        }
        return instanceId;
    }

    private UUID stepExecutionId(UUID instanceId) {
        return jdbcTemplate.queryForObject("SELECT id FROM step_executions WHERE workflow_instance_id = ?",
                UUID.class, instanceId);
    }

    private void insertApproval(Fixture fixture, UUID stepExecutionId, String status, Instant createdAt,
                                Instant decidedAt) {
        jdbcTemplate.update("""
                INSERT INTO approval_tasks (tenant_id, step_execution_id, assigned_role_code, status, created_at,
                    updated_at, decided_at)
                VALUES (?, ?, 'TENANT_ADMIN', ?, ?, ?, ?)
                """, fixture.tenantId(), stepExecutionId, status, timestamp(createdAt), timestamp(createdAt),
                timestamp(decidedAt));
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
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

    private record AttemptData(int number, String status, Instant startedAt, Instant finishedAt) { }
}
