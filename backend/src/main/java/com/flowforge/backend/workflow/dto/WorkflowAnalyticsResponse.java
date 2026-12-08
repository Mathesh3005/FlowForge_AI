package com.flowforge.backend.workflow.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkflowAnalyticsResponse(UUID workflowId, AnalyticsWindow window, String cohortDefinition,
                                        SampleCounts sampleCounts, WorkflowDuration workflowDuration,
                                        OutcomeRates outcomeRates, ApprovalMetrics approvalMetrics,
                                        StepMetricPage stepMetrics, List<TrendBucket> executionTrends,
                                        List<String> limitations) {
    public WorkflowAnalyticsResponse {
        executionTrends = List.copyOf(executionTrends);
        limitations = List.copyOf(limitations);
    }

    public record AnalyticsWindow(Instant from, Instant to, Instant asOf, String trendInterval) { }

    public record SampleCounts(long totalExecutions, long completed, long failed, long cancelled, long active) { }

    public record WorkflowDuration(String averageMetricId, Double averageMs, String minimumMetricId, Long minimumMs,
                                   String maximumMetricId, Long maximumMs, long sampleCount) { }

    public record OutcomeRates(String completionMetricId, Double completionRate, String failureMetricId,
                               Double failureRate, long terminalCount,
                               String denominatorDefinition) { }

    public record ApprovalMetrics(String averageDecisionWaitMetricId, Double averageDecisionWaitMs,
                                  long decisionCount, long cancelledCount, long expiredCount, long pendingCount,
                                  String pendingAgeMetricId, Double averagePendingAgeMs,
                                  long pendingAgeSampleCount, String pendingAgeDefinition) { }

    public record StepMetricPage(int page, int size, long totalElements, int totalPages, boolean hasNext,
                                 List<StepMetric> content) {
        public StepMetricPage {
            content = List.copyOf(content);
        }
    }

    public record StepMetric(String metricId, UUID workflowVersionId, int versionNumber, UUID workflowStepId,
                             String stepKey, String stepName, String stepType, long stepExecutionCount,
                             Double averageLogicalElapsedMs, long logicalElapsedSampleCount,
                             Long totalAttemptProcessingMs, Double averageAttemptProcessingMs,
                             long attemptProcessingSampleCount, long failedAttemptCount, long timedOutAttemptCount,
                             long retryCount, Double averageApprovalDecisionWaitMs, long approvalDecisionCount,
                             long cancelledApprovalCount, long pendingApprovalCount,
                             Double averagePendingApprovalAgeMs) { }

    public record TrendBucket(String metricId, Instant bucketStart, long launched, long completed, long failed,
                              long cancelled, long active) { }
}
