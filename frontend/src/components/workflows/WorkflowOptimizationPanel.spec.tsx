// @vitest-environment jsdom

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import "@testing-library/jest-dom/vitest";
import { cleanup, render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { WorkflowOptimizationPanel } from "./WorkflowOptimizationPanel";
import type { WorkflowAnalyticsResponse, WorkflowAiOptimizationResponse } from "../../lib/workflow-api";

const { getWorkflowAnalyticsMock, optimizeWorkflowMock } = vi.hoisted(() => ({
  getWorkflowAnalyticsMock: vi.fn(),
  optimizeWorkflowMock: vi.fn(),
}));

vi.mock("../../lib/workflow-api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../../lib/workflow-api")>();
  return { ...actual, getWorkflowAnalytics: getWorkflowAnalyticsMock, optimizeWorkflow: optimizeWorkflowMock };
});

const metrics: WorkflowAnalyticsResponse = {
  workflowId: "workflow-1",
  window: { from: "2026-01-01T00:00:00Z", to: "2026-02-01T00:00:00Z", asOf: "2026-02-01T00:00:00Z", trendInterval: "day" },
  cohortDefinition: "createdAt range",
  sampleCounts: { totalExecutions: 5, completed: 3, failed: 1, cancelled: 1, active: 0 },
  workflowDuration: { averageMetricId: "workflow.duration.average", averageMs: 120_000, minimumMetricId: "workflow.duration.minimum", minimumMs: 60_000, maximumMetricId: "workflow.duration.maximum", maximumMs: 180_000, sampleCount: 3 },
  outcomeRates: { completionMetricId: "workflow.outcome.completionRate", completionRate: 0.6, failureMetricId: "workflow.outcome.failureRate", failureRate: 0.2, terminalCount: 5, denominatorDefinition: "terminal outcomes" },
  approvalMetrics: { averageDecisionWaitMetricId: "approval.decisionWait.average", averageDecisionWaitMs: 30_000, decisionCount: 2, cancelledCount: 1, expiredCount: 0, pendingCount: 0, pendingAgeMetricId: "approval.pendingAge.average", averagePendingAgeMs: null, pendingAgeSampleCount: 0, pendingAgeDefinition: "censored" },
  stepMetrics: { page: 0, size: 20, totalElements: 1, totalPages: 1, hasNext: false, content: [{ metricId: "step:version-1:approval", workflowVersionId: "version-1", versionNumber: 1, workflowStepId: "step-1", stepKey: "approval", stepName: "Manager approval", stepType: "APPROVAL", stepExecutionCount: 5, averageLogicalElapsedMs: 45_000, logicalElapsedSampleCount: 5, totalAttemptProcessingMs: 15_000, averageAttemptProcessingMs: 5_000, attemptProcessingSampleCount: 3, failedAttemptCount: 1, timedOutAttemptCount: 1, retryCount: 2, averageApprovalDecisionWaitMs: 30_000, approvalDecisionCount: 2, cancelledApprovalCount: 1, pendingApprovalCount: 0, averagePendingApprovalAgeMs: null }] },
  executionTrends: [{ metricId: "trend:2026-01-01", bucketStart: "2026-01-01T00:00:00Z", launched: 5, completed: 3, failed: 1, cancelled: 1, active: 0 }],
  limitations: ["Observed correlations do not prove causes."],
};

const result: WorkflowAiOptimizationResponse = {
  metrics,
  ai: {
    summary: "The approval step shows elevated retries.",
    bottlenecks: [{ observation: "The approval step recorded two retries.", metricRefs: ["step:version-1:approval"] }],
    hypotheses: [{ hypothesis: "Hypothesis: assignment review may help.", metricRefs: ["step:version-1:approval"] }],
    recommendations: [{ suggestion: "Review assignment rules.", metricRefs: ["step:version-1:approval"], limitations: ["Correlation is not causation."] }],
    limitations: ["No resource telemetry is available."],
  },
};

const versions = [{ id: "version-1", versionNumber: 1, status: "PUBLISHED" as const, triggerType: "MANUAL", publishedAt: null, createdAt: "2026-01-01T00:00:00Z" }];

function renderPanel() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={queryClient}><WorkflowOptimizationPanel canReadAnalytics tenantId="tenant-1" workflowId="workflow-1" versions={versions} /></QueryClientProvider>);
}

beforeEach(() => {
  getWorkflowAnalyticsMock.mockReset().mockResolvedValue(metrics);
  optimizeWorkflowMock.mockReset().mockResolvedValue(result);
});
afterEach(cleanup);

describe("WorkflowOptimizationPanel", () => {
  it("renders measured metrics, filters, version groups, and trend buckets", async () => {
    renderPanel();
    expect(await screen.findByText("60.0%")).toBeInTheDocument();
    expect(screen.getByText("Manager approval")).toBeInTheDocument();
    expect(screen.getByText(/5 launched/)).toBeInTheDocument();
    await userEvent.selectOptions(screen.getByRole("combobox", { name: "Analytics version" }), "version-1");
    expect(await screen.findByText("Manager approval")).toBeInTheDocument();
    expect(getWorkflowAnalyticsMock).toHaveBeenLastCalledWith("tenant-1", "workflow-1", expect.objectContaining({ versionId: "version-1" }));
    expect(screen.getByLabelText("Analytics from date")).toBeInTheDocument();
    expect(screen.getByLabelText("Analytics to date")).toBeInTheDocument();
  });

  it("separates observations from hypotheses and renders recommendations with metric references", async () => {
    const user = userEvent.setup();
    renderPanel();
    await screen.findByText("Manager approval");
    await user.type(screen.getByLabelText(/Ask for an optimization analysis/), "Why are approvals slow?");
    await user.click(screen.getByRole("button", { name: "Analyze optimizations" }));
    expect(await screen.findByText("The approval step shows elevated retries.")).toBeInTheDocument();
    const article = screen.getByRole("heading", { name: "AI optimization analysis" }).closest("article") as HTMLElement;
    expect(within(article).getByText(/Observed bottlenecks/)).toBeInTheDocument();
    expect(within(article).getByText(/Hypotheses · possible causes/)).toBeInTheDocument();
    expect(within(article).getByText(/Recommendations · informational only/)).toBeInTheDocument();
    expect(within(article).getAllByText("step:version-1:approval")).toHaveLength(3);
    expect(screen.queryByRole("button", { name: /retry execution|execute workflow|publish/i })).not.toBeInTheDocument();
  });

  it("shows no-data, insufficient-sample, and retryable loading errors", async () => {
    getWorkflowAnalyticsMock.mockResolvedValueOnce({ ...metrics, sampleCounts: { totalExecutions: 0, completed: 0, failed: 0, cancelled: 0, active: 0 }, stepMetrics: { ...metrics.stepMetrics, content: [], totalElements: 0, totalPages: 0 }, executionTrends: [] });
    const first = renderPanel();
    expect(await screen.findByText("No executions match these filters.")).toBeInTheDocument();
    first.unmount();
    getWorkflowAnalyticsMock.mockResolvedValueOnce({ ...metrics, sampleCounts: { ...metrics.sampleCounts, totalExecutions: 1 } });
    const second = renderPanel();
    expect(await screen.findByText(/Insufficient sample/)).toBeInTheDocument();
    second.unmount();
    getWorkflowAnalyticsMock.mockRejectedValueOnce(new Error("Internal database details"));
    renderPanel();
    expect(await screen.findByText("Workflow analytics could not be loaded.")).toBeInTheDocument();
    expect(screen.queryByText("Internal database details")).not.toBeInTheDocument();
  });

  it("does not issue analytics requests without read permission", () => {
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(<QueryClientProvider client={queryClient}><WorkflowOptimizationPanel canReadAnalytics={false} tenantId="tenant-1" workflowId="workflow-1" versions={versions} /></QueryClientProvider>);
    expect(screen.getByText(/require WORKFLOW_RUN_READ/)).toBeInTheDocument();
    expect(getWorkflowAnalyticsMock).not.toHaveBeenCalled();
  });
});
