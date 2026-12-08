package com.flowforge.backend.workflow.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
public class WorkflowAnalyticsRepository {

    private final JdbcTemplate jdbcTemplate;

    public WorkflowAnalyticsRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Summary aggregateInstances(UUID tenantId, UUID workflowId, Instant from, Instant to, UUID versionId) {
        String sql = """
                SELECT COUNT(*) AS total_count,
                       COUNT(*) FILTER (WHERE status = 'COMPLETED') AS completed_count,
                       COUNT(*) FILTER (WHERE status = 'FAILED') AS failed_count,
                       COUNT(*) FILTER (WHERE status = 'CANCELLED') AS cancelled_count,
                       COUNT(*) FILTER (WHERE status IN ('PENDING', 'RUNNING', 'WAITING_FOR_APPROVAL')) AS active_count,
                       COUNT(*) FILTER (WHERE status = 'COMPLETED' AND started_at IS NOT NULL
                                                   AND completed_at IS NOT NULL AND completed_at >= started_at)
                           AS duration_sample_count,
                       AVG(EXTRACT(EPOCH FROM (completed_at - started_at)) * 1000.0)
                           FILTER (WHERE status = 'COMPLETED' AND started_at IS NOT NULL
                                               AND completed_at IS NOT NULL AND completed_at >= started_at)
                           ::double precision AS average_duration_ms,
                       MIN(EXTRACT(EPOCH FROM (completed_at - started_at)) * 1000.0)
                           FILTER (WHERE status = 'COMPLETED' AND started_at IS NOT NULL
                                               AND completed_at IS NOT NULL AND completed_at >= started_at)
                           ::double precision AS minimum_duration_ms,
                       MAX(EXTRACT(EPOCH FROM (completed_at - started_at)) * 1000.0)
                           FILTER (WHERE status = 'COMPLETED' AND started_at IS NOT NULL
                                               AND completed_at IS NOT NULL AND completed_at >= started_at)
                           ::double precision AS maximum_duration_ms
                FROM workflow_instances
                WHERE tenant_id = ? AND workflow_definition_id = ? AND created_at >= ? AND created_at < ?
                """ + versionPredicate(versionId, "workflow_version_id");
        List<Object> args = instanceArguments(tenantId, workflowId, from, to, versionId);
        return jdbcTemplate.queryForObject(sql, (rs, rowNum) -> new Summary(
                rs.getLong("total_count"), rs.getLong("completed_count"), rs.getLong("failed_count"),
                rs.getLong("cancelled_count"), rs.getLong("active_count"), rs.getLong("duration_sample_count"),
                nullableDouble(rs, "average_duration_ms"), nullableLong(rs, "minimum_duration_ms"),
                nullableLong(rs, "maximum_duration_ms")), args.toArray());
    }

    public ApprovalSummary aggregateApprovals(UUID tenantId, UUID workflowId, Instant from, Instant to,
                                               UUID versionId, Instant asOf) {
        String sql = """
                SELECT COUNT(*) FILTER (WHERE a.status IN ('APPROVED', 'REJECTED')) AS decision_count,
                       AVG(EXTRACT(EPOCH FROM (a.decided_at - a.created_at)) * 1000.0)
                           FILTER (WHERE a.status IN ('APPROVED', 'REJECTED') AND a.decided_at >= a.created_at)
                           ::double precision AS average_decision_wait_ms,
                       COUNT(*) FILTER (WHERE a.status = 'CANCELLED') AS cancelled_count,
                       COUNT(*) FILTER (WHERE a.status = 'EXPIRED') AS expired_count,
                       COUNT(*) FILTER (WHERE a.status = 'PENDING') AS pending_count,
                       COUNT(*) FILTER (WHERE a.status = 'PENDING' AND a.created_at <= ?) AS pending_age_sample_count,
                       AVG(EXTRACT(EPOCH FROM (? - a.created_at)) * 1000.0)
                           FILTER (WHERE a.status = 'PENDING' AND a.created_at <= ?)
                           ::double precision AS average_pending_age_ms
                FROM approval_tasks a
                JOIN step_executions se ON se.tenant_id = a.tenant_id AND se.id = a.step_execution_id
                JOIN workflow_instances i ON i.tenant_id = se.tenant_id AND i.id = se.workflow_instance_id
                WHERE i.tenant_id = ? AND i.workflow_definition_id = ? AND i.created_at >= ? AND i.created_at < ?
                """ + versionPredicate(versionId, "i.workflow_version_id");
        List<Object> args = new ArrayList<>(List.of(timestamp(asOf), timestamp(asOf), timestamp(asOf), tenantId,
                workflowId, timestamp(from), timestamp(to)));
        if (versionId != null) args.add(versionId);
        return jdbcTemplate.queryForObject(sql, (rs, rowNum) -> new ApprovalSummary(
                rs.getLong("decision_count"), nullableDouble(rs, "average_decision_wait_ms"),
                rs.getLong("cancelled_count"), rs.getLong("expired_count"), rs.getLong("pending_count"),
                rs.getLong("pending_age_sample_count"), nullableDouble(rs, "average_pending_age_ms")), args.toArray());
    }

    public List<StepMetricRow> findStepMetrics(UUID tenantId, UUID workflowId, Instant from, Instant to,
                                               UUID versionId, Instant asOf, int limit, int offset) {
        String sql = """
                WITH cohort AS (
                    SELECT id, tenant_id
                    FROM workflow_instances
                    WHERE tenant_id = ? AND workflow_definition_id = ? AND created_at >= ? AND created_at < ?
                """ + versionPredicate(versionId, "workflow_version_id") + """
                ), attempt_stats AS (
                    SELECT sa.tenant_id, sa.step_execution_id,
                           COUNT(*) FILTER (WHERE sa.status = 'FAILED') AS failed_attempt_count,
                           COUNT(*) FILTER (WHERE sa.status = 'TIMED_OUT') AS timed_out_attempt_count,
                           COUNT(*) FILTER (WHERE sa.attempt_number > 1) AS retry_count,
                           COUNT(*) FILTER (WHERE sa.finished_at IS NOT NULL AND sa.finished_at >= sa.started_at)
                               AS processing_sample_count,
                           SUM(EXTRACT(EPOCH FROM (sa.finished_at - sa.started_at)) * 1000.0)
                               FILTER (WHERE sa.finished_at IS NOT NULL AND sa.finished_at >= sa.started_at)
                               ::double precision AS total_processing_ms
                    FROM step_attempts sa
                    JOIN step_executions attempt_execution
                      ON attempt_execution.tenant_id = sa.tenant_id AND attempt_execution.id = sa.step_execution_id
                    JOIN cohort c ON c.tenant_id = attempt_execution.tenant_id
                                  AND c.id = attempt_execution.workflow_instance_id
                    GROUP BY sa.tenant_id, sa.step_execution_id
                ), approval_stats AS (
                    SELECT a.tenant_id, a.step_execution_id,
                           COUNT(*) FILTER (WHERE a.status IN ('APPROVED', 'REJECTED')) AS decision_count,
                           SUM(EXTRACT(EPOCH FROM (a.decided_at - a.created_at)) * 1000.0)
                               FILTER (WHERE a.status IN ('APPROVED', 'REJECTED') AND a.decided_at >= a.created_at)
                               ::double precision AS decision_wait_total_ms,
                           COUNT(*) FILTER (WHERE a.status = 'CANCELLED') AS cancelled_count,
                           COUNT(*) FILTER (WHERE a.status = 'PENDING') AS pending_count,
                           COUNT(*) FILTER (WHERE a.status = 'PENDING' AND a.created_at <= ?) AS pending_age_sample_count,
                           SUM(EXTRACT(EPOCH FROM (? - a.created_at)) * 1000.0)
                               FILTER (WHERE a.status = 'PENDING' AND a.created_at <= ?)
                               ::double precision AS pending_age_total_ms
                    FROM approval_tasks a
                    JOIN step_executions approval_execution
                      ON approval_execution.tenant_id = a.tenant_id AND approval_execution.id = a.step_execution_id
                    JOIN cohort c ON c.tenant_id = approval_execution.tenant_id
                                  AND c.id = approval_execution.workflow_instance_id
                    GROUP BY a.tenant_id, a.step_execution_id
                ), step_rows AS (
                    SELECT se.tenant_id, se.workflow_version_id, se.workflow_step_id, se.id AS step_execution_id,
                           se.status, se.started_at, se.finished_at,
                           COALESCE(attempt_stats.failed_attempt_count, 0) AS failed_attempt_count,
                           COALESCE(attempt_stats.timed_out_attempt_count, 0) AS timed_out_attempt_count,
                           COALESCE(attempt_stats.retry_count, 0) AS retry_count,
                           COALESCE(attempt_stats.processing_sample_count, 0) AS processing_sample_count,
                           COALESCE(attempt_stats.total_processing_ms, 0) AS total_processing_ms,
                           COALESCE(approval_stats.decision_count, 0) AS approval_decision_count,
                           COALESCE(approval_stats.decision_wait_total_ms, 0) AS decision_wait_total_ms,
                           COALESCE(approval_stats.cancelled_count, 0) AS cancelled_approval_count,
                           COALESCE(approval_stats.pending_count, 0) AS pending_approval_count,
                           COALESCE(approval_stats.pending_age_sample_count, 0) AS pending_age_sample_count,
                           COALESCE(approval_stats.pending_age_total_ms, 0) AS pending_age_total_ms
                    FROM cohort c
                    JOIN step_executions se ON se.tenant_id = c.tenant_id AND se.workflow_instance_id = c.id
                    JOIN workflow_steps ws ON ws.tenant_id = se.tenant_id
                                           AND ws.workflow_version_id = se.workflow_version_id
                                           AND ws.id = se.workflow_step_id
                    JOIN workflow_versions v ON v.tenant_id = se.tenant_id AND v.id = se.workflow_version_id
                    LEFT JOIN attempt_stats ON attempt_stats.tenant_id = se.tenant_id
                                           AND attempt_stats.step_execution_id = se.id
                    LEFT JOIN approval_stats ON approval_stats.tenant_id = se.tenant_id
                                            AND approval_stats.step_execution_id = se.id
                )
                SELECT rows.workflow_version_id, versions.version_number, rows.workflow_step_id,
                       steps.step_key, steps.name AS step_name, steps.step_type,
                       COUNT(*) AS step_execution_count,
                       COUNT(*) FILTER (WHERE rows.started_at IS NOT NULL AND rows.finished_at IS NOT NULL
                                                   AND rows.finished_at >= rows.started_at)
                           AS logical_elapsed_sample_count,
                       AVG(EXTRACT(EPOCH FROM (rows.finished_at - rows.started_at)) * 1000.0)
                           FILTER (WHERE rows.started_at IS NOT NULL AND rows.finished_at IS NOT NULL
                                               AND rows.finished_at >= rows.started_at)
                           ::double precision AS average_logical_elapsed_ms,
                       SUM(rows.total_processing_ms)::double precision AS total_attempt_processing_ms,
                       SUM(rows.processing_sample_count) AS attempt_processing_sample_count,
                       SUM(rows.total_processing_ms) / NULLIF(SUM(rows.processing_sample_count), 0)
                           ::double precision AS average_attempt_processing_ms,
                       SUM(rows.failed_attempt_count) AS failed_attempt_count,
                       SUM(rows.timed_out_attempt_count) AS timed_out_attempt_count,
                       SUM(rows.retry_count) AS retry_count,
                       SUM(rows.approval_decision_count) AS approval_decision_count,
                       SUM(rows.decision_wait_total_ms) / NULLIF(SUM(rows.approval_decision_count), 0)
                           ::double precision AS average_approval_wait_ms,
                       SUM(rows.cancelled_approval_count) AS cancelled_approval_count,
                       SUM(rows.pending_approval_count) AS pending_approval_count,
                       SUM(rows.pending_age_total_ms) / NULLIF(SUM(rows.pending_age_sample_count), 0)
                           ::double precision AS average_pending_approval_age_ms
                FROM step_rows rows
                JOIN workflow_steps steps ON steps.tenant_id = rows.tenant_id
                                          AND steps.workflow_version_id = rows.workflow_version_id
                                          AND steps.id = rows.workflow_step_id
                JOIN workflow_versions versions ON versions.tenant_id = rows.tenant_id
                                                 AND versions.id = rows.workflow_version_id
                GROUP BY rows.workflow_version_id, versions.version_number, rows.workflow_step_id,
                         steps.step_key, steps.name, steps.step_type
                ORDER BY versions.version_number, steps.step_key
                LIMIT ? OFFSET ?
                """;
        List<Object> args = new ArrayList<>(List.of(tenantId, workflowId, timestamp(from), timestamp(to)));
        if (versionId != null) args.add(versionId);
        args.add(timestamp(asOf));
        args.add(timestamp(asOf));
        args.add(timestamp(asOf));
        args.add(limit);
        args.add(offset);
        return jdbcTemplate.query(sql, (rs, rowNum) -> new StepMetricRow(
                rs.getObject("workflow_version_id", UUID.class), rs.getInt("version_number"),
                rs.getObject("workflow_step_id", UUID.class), rs.getString("step_key"),
                rs.getString("step_name"), rs.getString("step_type"), rs.getLong("step_execution_count"),
                rs.getLong("logical_elapsed_sample_count"), nullableDouble(rs, "average_logical_elapsed_ms"),
                nullableLong(rs, "total_attempt_processing_ms"), rs.getLong("attempt_processing_sample_count"),
                nullableDouble(rs, "average_attempt_processing_ms"), rs.getLong("failed_attempt_count"),
                rs.getLong("timed_out_attempt_count"), rs.getLong("retry_count"),
                rs.getLong("approval_decision_count"), nullableDouble(rs, "average_approval_wait_ms"),
                rs.getLong("cancelled_approval_count"), rs.getLong("pending_approval_count"),
                nullableDouble(rs, "average_pending_approval_age_ms")), args.toArray());
    }

    public long countStepMetricGroups(UUID tenantId, UUID workflowId, Instant from, Instant to, UUID versionId) {
        String sql = """
                SELECT COUNT(*) FROM (
                    SELECT se.workflow_version_id, se.workflow_step_id
                    FROM workflow_instances i
                    JOIN step_executions se ON se.tenant_id = i.tenant_id AND se.workflow_instance_id = i.id
                    JOIN workflow_steps ws ON ws.tenant_id = se.tenant_id
                                           AND ws.workflow_version_id = se.workflow_version_id
                                           AND ws.id = se.workflow_step_id
                    WHERE i.tenant_id = ? AND i.workflow_definition_id = ? AND i.created_at >= ? AND i.created_at < ?
                """ + versionPredicate(versionId, "i.workflow_version_id") + """
                    GROUP BY se.workflow_version_id, se.workflow_step_id
                ) metric_groups
                """;
        return jdbcTemplate.queryForObject(sql,
                instanceArguments(tenantId, workflowId, from, to, versionId).toArray(), Long.class);
    }

    public List<TrendRow> findExecutionTrends(UUID tenantId, UUID workflowId, Instant from, Instant to,
                                              UUID versionId, String interval) {
        String sql = """
                SELECT date_trunc(?, created_at) AS bucket_start, COUNT(*) AS launched,
                       COUNT(*) FILTER (WHERE status = 'COMPLETED') AS completed,
                       COUNT(*) FILTER (WHERE status = 'FAILED') AS failed,
                       COUNT(*) FILTER (WHERE status = 'CANCELLED') AS cancelled,
                       COUNT(*) FILTER (WHERE status IN ('PENDING', 'RUNNING', 'WAITING_FOR_APPROVAL')) AS active
                FROM workflow_instances
                WHERE tenant_id = ? AND workflow_definition_id = ? AND created_at >= ? AND created_at < ?
                """ + versionPredicate(versionId, "workflow_version_id") + """
                GROUP BY bucket_start
                ORDER BY bucket_start
                """;
        List<Object> args = new ArrayList<>(List.of(interval, tenantId, workflowId, timestamp(from), timestamp(to)));
        if (versionId != null) args.add(versionId);
        return jdbcTemplate.query(sql, (rs, rowNum) -> new TrendRow(
                rs.getTimestamp("bucket_start").toInstant(), rs.getLong("launched"), rs.getLong("completed"),
                rs.getLong("failed"), rs.getLong("cancelled"), rs.getLong("active")), args.toArray());
    }

    private static String versionPredicate(UUID versionId, String column) {
        return versionId == null ? "" : " AND " + column + " = ? ";
    }

    private static List<Object> instanceArguments(UUID tenantId, UUID workflowId, Instant from, Instant to,
                                                   UUID versionId) {
        List<Object> args = new ArrayList<>(List.of(tenantId, workflowId, timestamp(from), timestamp(to)));
        if (versionId != null) args.add(versionId);
        return args;
    }

    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        Object value = rs.getObject(column);
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        Object value = rs.getObject(column);
        return value instanceof Number number ? number.longValue() : null;
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }

    public record Summary(long totalCount, long completedCount, long failedCount, long cancelledCount,
                          long activeCount, long durationSampleCount, Double averageDurationMs,
                          Long minimumDurationMs, Long maximumDurationMs) { }

    public record ApprovalSummary(long decisionCount, Double averageDecisionWaitMs, long cancelledCount,
                                  long expiredCount, long pendingCount, long pendingAgeSampleCount,
                                  Double averagePendingAgeMs) { }

    public record StepMetricRow(UUID workflowVersionId, int versionNumber, UUID workflowStepId, String stepKey,
                                String stepName, String stepType, long stepExecutionCount,
                                long logicalElapsedSampleCount, Double averageLogicalElapsedMs,
                                Long totalAttemptProcessingMs, long attemptProcessingSampleCount,
                                Double averageAttemptProcessingMs, long failedAttemptCount,
                                long timedOutAttemptCount, long retryCount, long approvalDecisionCount,
                                Double averageApprovalWaitMs, long cancelledApprovalCount, long pendingApprovalCount,
                                Double averagePendingApprovalAgeMs) { }

    public record TrendRow(Instant bucketStart, long launched, long completed, long failed, long cancelled,
                           long active) { }
}
