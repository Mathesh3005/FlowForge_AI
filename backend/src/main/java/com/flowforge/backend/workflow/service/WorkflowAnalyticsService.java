package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsFilter;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse.AnalyticsWindow;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse.ApprovalMetrics;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse.OutcomeRates;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse.SampleCounts;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse.StepMetric;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse.StepMetricPage;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse.TrendBucket;
import com.flowforge.backend.workflow.dto.WorkflowAnalyticsResponse.WorkflowDuration;
import com.flowforge.backend.workflow.repository.WorkflowAnalyticsRepository;
import com.flowforge.backend.workflow.repository.WorkflowAnalyticsRepository.ApprovalSummary;
import com.flowforge.backend.workflow.repository.WorkflowAnalyticsRepository.StepMetricRow;
import com.flowforge.backend.workflow.repository.WorkflowAnalyticsRepository.Summary;
import com.flowforge.backend.workflow.repository.WorkflowAnalyticsRepository.TrendRow;
import com.flowforge.backend.workflow.repository.WorkflowDefinitionRepository;
import com.flowforge.backend.workflow.repository.WorkflowVersionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class WorkflowAnalyticsService {

    private static final Duration DEFAULT_WINDOW = Duration.ofDays(30);
    private static final Duration MAX_WINDOW = Duration.ofDays(366);
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_OFFSET = 1_000;

    private final WorkflowAnalyticsRepository analyticsRepository;
    private final WorkflowDefinitionRepository workflowRepository;
    private final WorkflowVersionRepository versionRepository;
    private final TenantAccessService tenantAccessService;
    private final RbacService rbacService;

    public WorkflowAnalyticsService(WorkflowAnalyticsRepository analyticsRepository,
                                    WorkflowDefinitionRepository workflowRepository,
                                    WorkflowVersionRepository versionRepository,
                                    TenantAccessService tenantAccessService, RbacService rbacService) {
        this.analyticsRepository = analyticsRepository;
        this.workflowRepository = workflowRepository;
        this.versionRepository = versionRepository;
        this.tenantAccessService = tenantAccessService;
        this.rbacService = rbacService;
    }

    @Transactional(readOnly = true)
    public WorkflowAnalyticsResponse getMetrics(UUID actorUserId, UUID tenantId, UUID workflowId,
                                                WorkflowAnalyticsFilter filter) {
        tenantAccessService.requireActiveTenantMembership(actorUserId, tenantId);
        rbacService.requirePermission(actorUserId, tenantId, "WORKFLOW_RUN_READ");
        workflowRepository.findByTenantIdAndId(tenantId, workflowId)
                .orElseThrow(WorkflowAnalyticsService::notFound);

        Instant asOf = Instant.now();
        Instant to = filter.to() == null ? asOf : filter.to();
        Instant from = filter.from() == null ? to.minus(DEFAULT_WINDOW) : filter.from();
        UUID versionId = filter.versionId();
        if (from.isAfter(to) || Duration.between(from, to).compareTo(MAX_WINDOW) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ANALYTICS_WINDOW",
                    "The analytics time range must be ordered and no longer than 366 days.");
        }
        if (versionId != null && versionRepository
                .findByTenantIdAndWorkflowDefinitionIdAndId(tenantId, workflowId, versionId).isEmpty()) {
            throw notFound();
        }
        int page = filter.page() == null ? 0 : filter.page();
        int size = filter.size() == null ? DEFAULT_PAGE_SIZE : filter.size();
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (long) page * size > MAX_OFFSET) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ANALYTICS_PAGE",
                    "Analytics pagination is outside the supported range.");
        }

        Summary summary = analyticsRepository.aggregateInstances(tenantId, workflowId, from, to, versionId);
        ApprovalSummary approvals = analyticsRepository.aggregateApprovals(tenantId, workflowId, from, to,
                versionId, asOf);
        long terminalCount = summary.completedCount() + summary.failedCount() + summary.cancelledCount();
        Double completionRate = terminalCount == 0 ? null : (double) summary.completedCount() / terminalCount;
        Double failureRate = terminalCount == 0 ? null : (double) summary.failedCount() / terminalCount;

        long totalStepMetrics = analyticsRepository.countStepMetricGroups(tenantId, workflowId, from, to, versionId);
        List<StepMetricRow> rows = analyticsRepository.findStepMetrics(tenantId, workflowId, from, to, versionId,
                asOf, size, page * size);
        List<StepMetric> stepMetrics = rows.stream().map(WorkflowAnalyticsService::toStepMetric).toList();
        int totalPages = totalStepMetrics == 0 ? 0 : (int) ((totalStepMetrics + size - 1) / size);
        String trendInterval = Duration.between(from, to).compareTo(Duration.ofDays(90)) <= 0 ? "day" : "week";
        List<TrendBucket> trends = analyticsRepository.findExecutionTrends(tenantId, workflowId, from, to, versionId,
                        trendInterval).stream().map(WorkflowAnalyticsService::toTrendBucket).toList();

        List<String> limitations = new ArrayList<>(List.of(
                "Execution cohorts use workflow_instances.created_at in the half-open interval [from, to); status is current as of the response timestamp.",
                "Step elapsed duration includes retry delays and approval waiting; attempt processing duration sums finished attempt intervals and excludes queue time.",
                "Pending approval age is right-censored at the response timestamp; cancelled and expired approvals are excluded from decision-wait averages.",
                "Durations and failure counts show observed patterns, not causal root causes; resource use and external-service latency are not persisted."));
        if ((long) page * size + rows.size() < totalStepMetrics) {
            limitations.add("Step metrics are paged; use the page and size fields to retrieve additional pinned-version groups.");
        }

        return new WorkflowAnalyticsResponse(workflowId,
                new AnalyticsWindow(from, to, asOf, trendInterval),
                "Cohort: workflow instances created in [from, to), optionally filtered by pinned workflow version; outcomes reflect current status.",
                new SampleCounts(summary.totalCount(), summary.completedCount(), summary.failedCount(),
                        summary.cancelledCount(), summary.activeCount()),
                new WorkflowDuration("workflow.duration.average", summary.averageDurationMs(),
                        "workflow.duration.minimum", summary.minimumDurationMs(), "workflow.duration.maximum",
                        summary.maximumDurationMs(), summary.durationSampleCount()),
                new OutcomeRates("workflow.outcome.completionRate", completionRate,
                        "workflow.outcome.failureRate", failureRate, terminalCount,
                        "Completed or failed or cancelled executions; active executions are excluded."),
                new ApprovalMetrics("approval.decisionWait.average", approvals.averageDecisionWaitMs(),
                        approvals.decisionCount(), approvals.cancelledCount(), approvals.expiredCount(),
                        approvals.pendingCount(), "approval.pendingAge.average", approvals.averagePendingAgeMs(),
                        approvals.pendingAgeSampleCount(), "Current pending age is asOf minus createdAt."),
                new StepMetricPage(page, size, totalStepMetrics, totalPages, page + 1 < totalPages, stepMetrics),
                trends, limitations);
    }

    private static StepMetric toStepMetric(StepMetricRow row) {
        return new StepMetric("step:" + row.workflowVersionId() + ":" + row.stepKey(), row.workflowVersionId(),
                row.versionNumber(), row.workflowStepId(), row.stepKey(), row.stepName(), row.stepType(),
                row.stepExecutionCount(), row.averageLogicalElapsedMs(), row.logicalElapsedSampleCount(),
                row.totalAttemptProcessingMs(), row.averageAttemptProcessingMs(), row.attemptProcessingSampleCount(),
                row.failedAttemptCount(), row.timedOutAttemptCount(), row.retryCount(),
                row.averageApprovalWaitMs(), row.approvalDecisionCount(), row.cancelledApprovalCount(),
                row.pendingApprovalCount(), row.averagePendingApprovalAgeMs());
    }

    private static TrendBucket toTrendBucket(TrendRow row) {
        return new TrendBucket("trend:" + row.bucketStart(), row.bucketStart(), row.launched(), row.completed(),
                row.failed(), row.cancelled(), row.active());
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested workflow was not found.");
    }
}
